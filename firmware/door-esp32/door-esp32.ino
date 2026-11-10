// =============================================================================
// Firmware cua tu dong (ADR-0013, spec 2026-10-18 muc 8). Mot ban cho moi cua.
//
// ESP32 nhan lenh mo qua MQTT srp/door/{deviceId}/cmd, bat relay trong holdMs roi
// tu khoa lai bang timer (khong cho lenh dong). Bao trang thai retained len
// srp/door/{deviceId}/state, LWT {"online":false} khi mat ket noi.
// Hanh vi khop cua gia tools/cua-gia/cua_gia.py.
//
// Thu vien: WiFiManager (tzapu), PubSubClient, ArduinoJson v7. Board: ESP32 core 3.x.
// =============================================================================
#include <WiFi.h>
#include <WiFiManager.h>
#include <PubSubClient.h>
#include <ArduinoJson.h>
#include <Preferences.h>
#include <time.h>
#include <Wire.h>
#include <LiquidCrystal_I2C.h>

// --- Chan va hang so ----------------------------------------------------------
const int RELAY = 4;           // IN cua module relay
const int COI = 5;             // coi bao (kich muc cao)
const bool CO_CAM_BIEN = false; // chua lap MC-38 -> khong bao doorOpen
const int CAM_BIEN = 27;       // MC-38: LOW = cua dong (nam cham sat), HIGH = cua mo
const unsigned long COI_MO_MS = 200;   // tieng bip ngan khi mo cua
const int NUT_BOOT = 0;        // nut BOOT tren mach, giu 5 giay = xoa cau hinh
const int RELAY_BAT = HIGH;    // doi thanh LOW neu module relay kich muc thap
const int RELAY_TAT = (RELAY_BAT == HIGH) ? LOW : HIGH;
const char *FW = "1.0.0";

const char *AP_CAU_HINH = "SRP-Door-Setup";
const char *MQTT_USER = "srp-door";
const uint16_t MQTT_PORT = 1883;
const unsigned long CHONG_DOI_MS = 50;
const unsigned long GIU_NUT_XOA_MS = 5000;
const unsigned long THU_LAI_MQTT_MS = 5000;
const time_t GIO_HOP_LE = 1700000000;   // truoc moc nay = dong ho chua dong bo NTP
const long HOLD_MIN = 500, HOLD_MAX = 10000;

// --- Trang thai ---------------------------------------------------------------
Preferences prefs;
WiFiClient net;
PubSubClient mqtt(net);
LiquidCrystal_I2C lcd(0x27, 16, 2);   // khong len chu thi doi 0x3F

char mayChu[64] = "";    // dia chi broker (IP may chu trong LAN)
char matKhau[64] = "";   // mat khau tai khoan srp-door
WiFiManagerParameter pMayChu("may_chu", "Dia chi may chu (IP broker MQTT)", "", 63);
WiFiManagerParameter pMatKhau("mat_khau", "Mat khau thiet bi", "", 63, "type='password'");

String deviceId, topicCmd, topicState, topicAlarm;
String cmdIdCuoi = "";

bool dangMo = false;              // relay dang bat (cua dang mo khoa)
unsigned long moLuc = 0, giuMoMs = 0;

bool cuaMo = false;               // canh cua theo MC-38 (da chong doi)
int camBienTho = HIGH;
unsigned long camBienDoiLuc = 0;

bool dangGiuNut = false;
unsigned long giuNutTu = 0;

unsigned long lanThuMqtt = 0;
bool daBaoGio = false;

bool coiDangKeu = false;
unsigned long coiLuc = 0, coiKeuMs = 0;
bool dangBaoDong = false;   // LCD dang hien "Sai!" — het coi thi ve man hinh cho

// --- Ham phu ------------------------------------------------------------------

void hienThi(const char *dong1, const char *dong2) {
  lcd.clear();
  lcd.setCursor(0, 0);
  lcd.print(dong1);
  lcd.setCursor(0, 1);
  lcd.print(dong2);
}

void manHinhCho() { hienThi("Moi quet", "guong mat"); }

// deviceId = "ESP32-" + 6 hex cuoi MAC (in hoa). getEfuseMac: byte 0 cua MAC o bit thap nhat.
String taoDeviceId() {
  uint64_t mac = ESP.getEfuseMac();
  char buf[16];
  snprintf(buf, sizeof(buf), "ESP32-%02X%02X%02X",
           (uint8_t)(mac >> 24), (uint8_t)(mac >> 32), (uint8_t)(mac >> 40));
  return String(buf);
}

void docCauHinh() {
  prefs.begin("srp-door", true);
  prefs.getString("mayChu", mayChu, sizeof(mayChu));
  prefs.getString("matKhau", matKhau, sizeof(matKhau));
  prefs.end();
}

// WiFiManager goi khi nguoi dung bam Save tren portal.
void luuThamSo() {
  strlcpy(mayChu, pMayChu.getValue(), sizeof(mayChu));
  strlcpy(matKhau, pMatKhau.getValue(), sizeof(matKhau));
  prefs.begin("srp-door", false);
  prefs.putString("mayChu", mayChu);
  prefs.putString("matKhau", matKhau);
  prefs.end();
  Serial.printf("Da luu cau hinh: may chu %s\n", mayChu);
}

void baoTrangThai() {
  if (!mqtt.connected()) return;   // ket noi lai se bao day du
  JsonDocument doc;
  doc["online"] = true;
  doc["locked"] = !dangMo;
  if (CO_CAM_BIEN) doc["doorOpen"] = cuaMo;
  doc["fw"] = FW;
  doc["ip"] = WiFi.localIP().toString();
  char buf[192];
  serializeJson(doc, buf, sizeof(buf));
  mqtt.publish(topicState.c_str(), buf, true);
}

void khoaLai() {
  digitalWrite(RELAY, RELAY_TAT);
  dangMo = false;
  Serial.println("Da KHOA lai");
  manHinhCho();
  baoTrangThai();
}

void moKhoa(long holdMs) {
  digitalWrite(RELAY, RELAY_BAT);
  dangMo = true;
  moLuc = millis();       // lenh moi khi dang mo -> tinh lai tu luc nay
  giuMoMs = holdMs;
  Serial.printf("MO cua %ld ms (cmdId %s)\n", holdMs, cmdIdCuoi.c_str());
  hienThi("Moi vao :)))))", "");
  batCoi(COI_MO_MS);
  dangBaoDong = false;
  baoTrangThai();
}

void batCoi(unsigned long ms) {
  digitalWrite(COI, HIGH);
  coiDangKeu = true;
  coiLuc = millis();
  coiKeuMs = ms;
}

// Nguoi la tai cong: coi keu + LCD, KHONG dung toi relay.
void baoDong(long ms) {
  Serial.printf("BAO DONG nguoi la %ld ms\n", ms);
  batCoi(ms);
  if (!dangMo) {
    hienThi("Sai!", "Moi quet lai");
    dangBaoDong = true;
  }
}

// Lenh: {"cmdId":"<uuid>","holdMs":3000,"expiresAt":<epoch giay>}. Topic .../alarm = bao dong,
// .../cmd = mo cua. Cung kiem han + cmdId.
void nhanLenh(char *topic, uint8_t *payload, unsigned int len) {
  bool laBaoDong = topicAlarm == topic;
  JsonDocument doc;
  DeserializationError loi = deserializeJson(doc, payload, len);
  if (loi) {
    Serial.printf("Bo lenh: khong phai JSON (%s)\n", loi.c_str());
    return;
  }
  time_t bayGio = time(nullptr);
  if (bayGio < GIO_HOP_LE) {
    Serial.println("Bo lenh: dong ho chua dong bo NTP");
    return;
  }
  double hetHan = doc["expiresAt"] | 0.0;
  if ((double)bayGio > hetHan) {
    Serial.printf("Bo lenh het han: expiresAt %.0f, bay gio %ld\n", hetHan, (long)bayGio);
    return;
  }
  const char *cmdId = doc["cmdId"] | "";
  if (cmdIdCuoi == cmdId) {
    Serial.println("Bo lenh trung cmdId");
    return;
  }
  long hold = doc["holdMs"] | 3000L;
  hold = constrain(hold, HOLD_MIN, HOLD_MAX);
  cmdIdCuoi = cmdId;
  if (laBaoDong) baoDong(hold);
  else moKhoa(hold);
}

void ketNoiMqtt() {
  if (WiFi.status() != WL_CONNECTED) return;
  if (lanThuMqtt != 0 && millis() - lanThuMqtt < THU_LAI_MQTT_MS) return;
  lanThuMqtt = millis();
  Serial.printf("Ket noi MQTT %s:%u voi ma %s ...\n", mayChu, MQTT_PORT, deviceId.c_str());
  if (mqtt.connect(deviceId.c_str(), MQTT_USER, matKhau,
                   topicState.c_str(), 1, true, "{\"online\":false}")) {
    Serial.println("Da ket noi MQTT");
    baoTrangThai();
    mqtt.subscribe(topicCmd.c_str(), 1);
    mqtt.subscribe(topicAlarm.c_str(), 1);
  } else {
    Serial.printf("Ket noi MQTT that bai, ma loi %d, thu lai sau 5 giay\n", mqtt.state());
  }
}

void capNhatRelay() {
  if (dangMo && millis() - moLuc >= giuMoMs) khoaLai();
  if (coiDangKeu && millis() - coiLuc >= coiKeuMs) {
    digitalWrite(COI, LOW);
    coiDangKeu = false;
    if (dangBaoDong) {
      dangBaoDong = false;
      if (!dangMo) manHinhCho();
    }
  }
}

void capNhatCamBien() {
  if (!CO_CAM_BIEN) return;
  int doc = digitalRead(CAM_BIEN);
  if (doc != camBienTho) {
    camBienTho = doc;
    camBienDoiLuc = millis();
  }
  bool mo = (camBienTho == HIGH);
  if (mo != cuaMo && millis() - camBienDoiLuc >= CHONG_DOI_MS) {
    cuaMo = mo;
    Serial.printf("Canh cua: %s\n", cuaMo ? "MO" : "DONG");
    baoTrangThai();
  }
}

void xoaCauHinh() {
  Serial.println("Giu BOOT 5 giay: xoa WiFi + cau hinh, khoi dong lai");
  digitalWrite(RELAY, RELAY_TAT);
  WiFiManager wm;
  wm.resetSettings();
  prefs.begin("srp-door", false);
  prefs.clear();
  prefs.end();
  ESP.restart();
}

void kiemNutBoot() {
  if (digitalRead(NUT_BOOT) == LOW) {
    if (!dangGiuNut) {
      dangGiuNut = true;
      giuNutTu = millis();
    } else if (millis() - giuNutTu >= GIU_NUT_XOA_MS) {
      xoaCauHinh();
    }
  } else {
    dangGiuNut = false;
  }
}

// --- Chuong trinh chinh -------------------------------------------------------

void setup() {
  // KHOA truoc moi thu khac: mat dien / khoi dong lai khong bao gio de cua mo.
  // (core 3.x bo qua digitalWrite truoc pinMode nen phai pinMode truoc.)
  pinMode(RELAY, OUTPUT);
  digitalWrite(RELAY, RELAY_TAT);
  pinMode(COI, OUTPUT);
  digitalWrite(COI, LOW);

  Serial.begin(115200);
  lcd.init();
  lcd.backlight();
  hienThi("Dang ket noi", "WiFi...");
  pinMode(CAM_BIEN, INPUT_PULLUP);
  pinMode(NUT_BOOT, INPUT_PULLUP);
  camBienTho = digitalRead(CAM_BIEN);
  cuaMo = (camBienTho == HIGH);

  deviceId = taoDeviceId();
  topicCmd = "srp/door/" + deviceId + "/cmd";
  topicState = "srp/door/" + deviceId + "/state";
  topicAlarm = "srp/door/" + deviceId + "/alarm";
  Serial.printf("\nCua tu dong SRP fw %s, ma thiet bi %s\n", FW, deviceId.c_str());

  docCauHinh();
#if __has_include("cau_hinh_rieng.h")
  // Nap san cau hinh luc bien dich (file bi gitignore), bo qua portal lan dau.
#include "cau_hinh_rieng.h"
  if (strlen(mayChu) == 0) {
    WiFi.mode(WIFI_STA);
    WiFi.begin(SRP_WIFI_SSID, SRP_WIFI_PASS);   // ESP32 luu lai, autoConnect ben duoi dung tiep
    strlcpy(mayChu, SRP_MAY_CHU, sizeof(mayChu));
    strlcpy(matKhau, SRP_MAT_KHAU, sizeof(matKhau));
    prefs.begin("srp-door", false);
    prefs.putString("mayChu", mayChu);
    prefs.putString("matKhau", matKhau);
    prefs.end();
    Serial.printf("Nap san cau hinh: WiFi %s, may chu %s\n", SRP_WIFI_SSID, mayChu);
  }
#endif
  pMayChu.setValue(mayChu, 63);
  pMatKhau.setValue(matKhau, 63);

  WiFi.mode(WIFI_STA);
  WiFiManager wm;
  wm.addParameter(&pMayChu);
  wm.addParameter(&pMatKhau);
  wm.setSaveParamsCallback(luuThamSo);
  wm.setConfigPortalTimeout(300);   // het 5 phut khong ai cau hinh -> khoi dong lai, thu WiFi cu
  wm.setAPCallback([](WiFiManager *) { hienThi("Cau hinh WiFi:", AP_CAU_HINH); });

  bool ok;
  if (strlen(mayChu) == 0) {
    Serial.printf("Chua co cau hinh, phat WiFi %s\n", AP_CAU_HINH);
    ok = wm.startConfigPortal(AP_CAU_HINH);
  } else {
    ok = wm.autoConnect(AP_CAU_HINH);
  }
  // Phong khi callback khong chay (vd chi luu trang WiFi): o tren portal khac gia tri dang co -> luu.
  if (strcmp(pMayChu.getValue(), mayChu) != 0 || strcmp(pMatKhau.getValue(), matKhau) != 0) luuThamSo();
  if (!ok || strlen(mayChu) == 0) {
    Serial.println("Chua ket noi duoc WiFi / chua nhap may chu, khoi dong lai");
    ESP.restart();
  }
  WiFi.setAutoReconnect(true);
  Serial.printf("Da ket noi WiFi, IP %s\n", WiFi.localIP().toString().c_str());
  manHinhCho();

  configTime(0, 0, "pool.ntp.org", "time.google.com");   // epoch UTC, khong can mui gio

  mqtt.setServer(mayChu, MQTT_PORT);
  mqtt.setCallback(nhanLenh);
  mqtt.setKeepAlive(20);
  mqtt.setSocketTimeout(3);   // ket noi treo it nhat co the
}

void loop() {
  capNhatRelay();
  capNhatCamBien();
  kiemNutBoot();

  if (!daBaoGio && time(nullptr) >= GIO_HOP_LE) {
    daBaoGio = true;
    Serial.println("Da dong bo gio NTP");
  }

  if (mqtt.connected()) {
    mqtt.loop();
  } else if (!dangMo) {
    // Khong thu ket noi khi relay dang bat: connect() chan vai giay, se tre gio khoa.
    ketNoiMqtt();
  }
}
