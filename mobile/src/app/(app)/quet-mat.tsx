import { useCallback, useEffect, useRef, useState } from 'react';
import { Linking, Platform, Pressable, StyleSheet, Text, View, type LayoutChangeEvent } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useIsFocused } from 'expo-router';
import { CameraView, useCameraPermissions, type CameraType } from 'expo-camera';
import { ApiError } from '../../api/client';
import { quetMatApi, type Direction, type FaceDecision, type FaceResult } from '../../api/quetMat';
import { gatesApi, type Gate } from '../../api/gates';
import { useTrongCa } from '../../auth/useTrongCa';
import { Alert, Badge, Button, ChonMot, EmptyState, Field, Panel, Screen, Segmented, colors, radius, space, text, toast } from '../../ui';
import { Verdict, verdictStyles, type VerdictTone } from '../../features/thiet-bi/Verdict';
import { NgoaiCaBanner } from '../../components/NgoaiCaBanner';
import { BangMoCua } from '../../features/thiet-bi/BangMoCua';
import { AnhCatMat, type KhungDaGui } from '../../features/thiet-bi/AnhCatMat';
import { chonCoAnh } from '../../features/thiet-bi/camera';

/** Nhịp gửi khung hình: 2 khung/giây, đúng nhịp backend thiết kế cho kiosk. */
const NHIP_MS = 500;

/**
 * Cạnh dài nhất của ảnh gửi lên. Không có canvas để thu nhỏ như web nên chọn luôn cỡ chụp
 * của camera ≤ mốc này. Thu nhỏ quá tay thì khuôn mặt còn quá ít pixel và điểm đối chiếu tụt.
 */
const BE_RONG_TOI_DA = 1280;

/** Số dòng nhật ký giữ lại trên màn hình. */
const SO_DONG_NHAT_KY = 30;

const MAU: Record<FaceDecision, string> = {
  ALLOWED: '#10b981',
  PENDING: '#f59e0b',
  DENIED: '#f43f5e',
};

const NHAN: Record<FaceDecision, string> = {
  ALLOWED: 'CHO QUA',
  PENDING: 'CHỜ CHỐT',
  DENIED: 'TỪ CHỐI',
};

/** Đã cho vào trong thời gian nghỉ: không báo xanh lại, cửa không mở lại. */
const MAU_DA_CHO_QUA = '#64748b';
const NHAN_DA_CHO_QUA = 'ĐÃ CHO QUA';

const laKhungLapChoQua = (m: FaceResult) => m.decision === 'ALLOWED' && m.recorded === false;

const TONE: Record<FaceDecision, VerdictTone> = { ALLOWED: 'allow', PENDING: 'pending', DENIED: 'deny' };

/** Khuôn mặt lớn nhất (gần camera nhất) trong khung — là người đang đứng trước cổng. */
function matChinh(mats: FaceResult[]): FaceResult | null {
  let tot: FaceResult | null = null;
  for (const m of mats) {
    const dt = (m.bbox[2] ?? 0) * (m.bbox[3] ?? 0);
    if (!tot || dt > (tot.bbox[2] ?? 0) * (tot.bbox[3] ?? 0)) tot = m;
  }
  return tot;
}

interface DongNhatKy {
  stt: number;
  gio: string;
  decision: FaceDecision;
  similarity: number;
  residentId: string | null;
  reason: string | null;
}

/** Tên, căn hộ và trạng thái đã tra được của một cư dân, nhớ lại để dùng về sau. */
interface TenCuDan {
  ten: string | null;
  canHo: string | null;
  trangThai: 'ACTIVE' | 'MOVED_OUT' | null;
}

/** Một lượt chờ bảo vệ chốt, kèm ĐÚNG khung hình đã gửi để cắt ảnh khuôn mặt. */
interface MucChoChot {
  pendingId: string;
  ket: FaceResult;
  khung: KhungDaGui | null;
}

/** Kết quả của khung hình mới nhất, kèm kích thước ẢNH đã gửi để quy đổi bbox. */
interface KhungKetQua {
  anhW: number;
  anhH: number;
  mats: FaceResult[];
}

const KHUNG_RONG: KhungKetQua = { anhW: 0, anhH: 0, mats: [] };

export default function QuetMatPage() {
  const { chiXem } = useTrongCa();
  const dangHien = useIsFocused();
  const [gate, setGate] = useState('CONG_CHINH');
  const [direction, setDirection] = useState<Direction>('IN');
  /**
   * Chọn CỔNG là xong: cổng có webcam (KIOSK) thì quét bằng `ma` + chiều của webcam đó. Cổng
   * dùng camera IP (máy chủ tự quét) hoặc chưa có camera thì không quét ở đây, chỉ còn nút mở
   * cửa của cổng. congChon '' = cổng nhập tay: gõ mã cổng + chọn chiều bằng tay như trước.
   */
  const [gates, setGates] = useState<Gate[]>([]);
  const [congChon, setCongChon] = useState('');
  const camCong = gates.find(g => g.id === congChon)?.camera ?? null;
  const doorCong = gates.find(g => g.id === congChon)?.door ?? null;
  const quetDuoc = !congChon || camCong?.loai === 'KIOSK';
  const [dangQuet, setDangQuet] = useState(false);

  function chonCong(id: string, gs = gates) {
    setCongChon(id);
    const g = gs.find(x => x.id === id);
    if (!g) return;
    setGate(g.ma);
    if (g.camera?.loai === 'KIOSK') setDirection(g.camera.direction);
    else setDangQuet(false);
  }

  useEffect(() => {
    gatesApi.list().then(gs => {
      setGates(gs);
      // Ưu tiên cổng đã có webcam — mở màn là quét được ngay.
      const dau = gs.find(g => g.camera?.loai === 'KIOSK') ?? gs[0];
      if (dau) chonCong(dau.id, gs);
    }).catch(() => { /* không tải được thì vẫn dùng cổng nhập tay */ });
    // eslint-disable-next-line react-hooks/exhaustive-deps -- chỉ nạp một lần khi mở màn
  }, []);

  /* ── Camera: xin quyền khi vào màn; CameraView chỉ gắn khi màn đang hiện ── */
  const [quyen, xinQuyen] = useCameraPermissions();
  const [mat, setMat] = useState<CameraType>('back');
  const [sanSang, setSanSang] = useState(false);
  const [coAnh, setCoAnh] = useState<string | undefined>();
  const [loiMoCamera, setLoiMoCamera] = useState<string | null>(null);
  const camRef = useRef<CameraView>(null);

  useEffect(() => {
    if (quyen && !quyen.granted && quyen.canAskAgain) void xinQuyen();
  }, [quyen, xinQuyen]);

  const loiCamera = loiMoCamera ?? (quyen && !quyen.granted
    ? quyen.canAskAgain
      ? 'Ứng dụng cần quyền dùng camera để quét mặt. Bấm "Cấp quyền camera" rồi chọn Cho phép.'
      : 'Ứng dụng đã bị chặn quyền dùng camera. Mở Cài đặt, cho phép camera rồi quay lại màn này.'
    : null);

  /** Cảnh báo của vòng quét (503 ai-service chết, mất mạng...). */
  const [canhBao, setCanhBao] = useState<string | null>(null);
  const [loiChot, setLoiChot] = useState<string | null>(null);

  const [khungKetQua, setKhungKetQua] = useState<KhungKetQua>(KHUNG_RONG);
  const [dangCho, setDangCho] = useState<MucChoChot[]>([]);
  /**
   * Tên đã tra được, nhớ theo residentId. Backend cố ý KHÔNG tra tên cho
   * ALLOWED/DENIED, nên đây là đường duy nhất để nhật ký hiện tên người.
   */
  const [tenDaBiet, setTenDaBiet] = useState<Record<string, TenCuDan>>({});
  const [nhatKy, setNhatKy] = useState<DongNhatKy[]>([]);
  const [dangChot, setDangChot] = useState<string | null>(null);
  /** Kích thước hộp xem trước — để quy đổi bbox (pixel ảnh) sang điểm màn hình. */
  const [hop, setHop] = useState({ w: 0, h: 0 });

  /** Cờ "đang bay": nhịp mới bỏ qua khi nhịp trước chưa trả về, tránh dồn request. */
  const dangBayRef = useRef(false);
  const sttRef = useRef(0);
  /** pendingId đã có dòng nhật ký — một lượt chờ chốt chỉ lên nhật ký một lần. */
  const choDaGhiRef = useRef(new Set<string>());

  /* ── Chụp một khung hình ra JPEG (file tạm) ── */
  const chupKhung = useCallback(async (): Promise<KhungDaGui | null> => {
    const cam = camRef.current;
    if (!cam || !sanSang) return null;
    try {
      const anh = await cam.takePictureAsync({ quality: 0.85, shutterSound: false });
      return { uri: anh.uri, w: anh.width, h: anh.height };
    } catch {
      // Camera vừa bị tạm dừng (app xuống nền, đổi camera) — bỏ nhịp này, không phải lỗi máy chủ.
      return null;
    }
  }, [sanSang]);

  /** Nhớ tên vừa tra được để các dòng nhật ký của cùng người hiện tên, không hiện id. */
  const ghiNhoTen = useCallback((mats: FaceResult[]) => {
    const them: Record<string, TenCuDan> = {};
    for (const m of mats) {
      if (!m.residentId) continue;
      if (!m.subjectName && !m.apartmentCode && !m.residentStatus) continue;
      them[m.residentId] = {
        ten: m.subjectName ?? null,
        canHo: m.apartmentCode ?? null,
        trangThai: m.residentStatus ?? null,
      };
    }
    if (Object.keys(them).length > 0) setTenDaBiet(cu => ({ ...cu, ...them }));
  }, []);

  const themNhatKy = useCallback((mats: FaceResult[]) => {
    // Chỉ thêm dòng khi khung thật sự là một sự kiện mới: backend đã ghi (recorded),
    // hoặc một lượt chờ chốt mới. Kiosk bắn 2 khung/giây, thêm mọi khung là spam.
    const moi = mats.filter(m => {
      if (m.decision === 'PENDING') {
        if (!m.pendingId || choDaGhiRef.current.has(m.pendingId)) return false;
        choDaGhiRef.current.add(m.pendingId);
        return true;
      }
      return m.recorded !== false;
    });
    if (moi.length === 0) return;
    const gio = new Date().toLocaleTimeString('vi-VN');
    const dong = moi.map(m => ({
      stt: ++sttRef.current,
      gio,
      decision: m.decision,
      similarity: m.similarity,
      residentId: m.residentId,
      reason: m.reason,
    }));
    setNhatKy(cu => [...dong.reverse(), ...cu].slice(0, SO_DONG_NHAT_KY));
  }, []);

  /* ── Một nhịp quét ── */
  const motNhip = useCallback(async () => {
    if (dangBayRef.current) return;
    // Bật cờ TRƯỚC khi await bất cứ thứ gì, kể cả lúc chụp khung: nếu bật sau thì
    // hai nhịp liên tiếp cùng lọt qua cửa và request lại dồn đống.
    dangBayRef.current = true;
    try {
      const khung = await chupKhung();
      if (!khung) return;

      const mats = await quetMatApi.identify({ uri: khung.uri, name: 'frame.jpg', type: 'image/jpeg' }, gate.trim() || 'CONG_CHINH', direction);
      setCanhBao(null);
      setKhungKetQua({ anhW: khung.w, anhH: khung.h, mats });
      themNhatKy(mats);
      ghiNhoTen(mats);

      // Giữ ĐÚNG khung hình vừa gửi cho lượt chờ: người đã cử động thì ảnh mới không
      // còn là ảnh đã sinh ra điểm số này.
      const moi: MucChoChot[] = [];
      for (const m of mats) {
        if (m.decision !== 'PENDING' || !m.pendingId) continue;
        moi.push({ pendingId: m.pendingId, ket: m, khung });
      }

      // Khử trùng theo pendingId: cùng một người đứng trước camera sẽ rơi vào nhiều
      // khung hình liên tiếp, nhưng backend chỉ mở một lượt chờ cho mỗi lần.
      if (moi.length > 0) {
        setDangCho(cu => {
          const daCo = new Set(cu.map(p => p.pendingId));
          const them = moi.filter(m => !daCo.has(m.pendingId));
          return them.length > 0 ? [...them, ...cu] : cu;
        });
      }
    } catch (e) {
      setKhungKetQua(KHUNG_RONG);
      if (e instanceof ApiError && (e.status === 401 || e.status === 403)) {
        // Hai lỗi này không tự khỏi, quét tiếp chỉ spam gateway.
        setDangQuet(false);
        setCanhBao(
          e.status === 401
            ? 'Phiên đăng nhập đã hết hạn. Đăng xuất rồi đăng nhập lại để quét tiếp.'
            : e.detail || 'Tài khoản này không có quyền quét mặt tại cổng (cần vai trò SECURITY).'
        );
        return;
      }
      // 503 = ai-service chết. KHÔNG dừng vòng quét: dịch vụ có thể sống lại, và
      // bảo vệ cần thấy cảnh báo để chuyển sang kiểm tra tay chứ không phải màn im.
      setCanhBao(
        e instanceof ApiError ? e.detail : 'Không gọi được máy chủ — kiểm tra kết nối mạng.'
      );
    } finally {
      dangBayRef.current = false;
    }
  }, [chupKhung, gate, direction, themNhatKy, ghiNhoTen]);

  /* ── Vòng quét: dừng hẳn khi tắt hoặc khi rời màn ── */
  useEffect(() => {
    if (!dangQuet || !dangHien) return;
    let huy = false;
    let id: ReturnType<typeof setTimeout> | undefined;

    // Lên lịch sau khi nhịp trước kết thúc, không dùng setInterval: request chậm thì
    // các nhịp bị bỏ làm kết quả nhìn như chỉ cập nhật 1–2 lần.
    const lap = async () => {
      if (huy) return;
      await motNhip();
      if (!huy) id = setTimeout(lap, NHIP_MS);
    };

    void lap();
    return () => {
      huy = true;
      if (id !== undefined) clearTimeout(id);
    };
  }, [dangQuet, dangHien, motNhip]);

  const doiTrangThaiQuet = () => {
    setDangQuet(d => {
      if (d) {
        setKhungKetQua(KHUNG_RONG);
        setCanhBao(null);
      }
      return !d;
    });
  };

  /* ── Bảo vệ chốt một lượt chờ ── */
  const chot = async (pendingId: string, allow: boolean) => {
    setDangChot(pendingId);
    setLoiChot(null);
    try {
      const kq = await quetMatApi.confirm(pendingId, allow);
      setDangCho(cu => cu.filter(p => p.pendingId !== pendingId));
      themNhatKy([kq]);
      ghiNhoTen([kq]);
      toast(allow ? 'Đã cho vào và ghi nhật ký.' : 'Đã từ chối và ghi nhật ký.');
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) {
        // Lượt chờ đã được chốt rồi (hoặc hết hạn) — bỏ khỏi danh sách để bảo vệ
        // không bấm lại mãi, vì một pendingId chỉ dùng được một lần.
        setDangCho(cu => cu.filter(p => p.pendingId !== pendingId));
        setLoiChot('Lượt chờ này đã được chốt trước đó hoặc đã hết hạn.');
      } else {
        setLoiChot(e instanceof ApiError ? e.detail : 'Không chốt được lượt chờ này.');
      }
    } finally {
      setDangChot(null);
    }
  };

  const demTheoQuyetDinh = (d: FaceDecision) => nhatKy.filter(n => n.decision === d).length;

  // Kết quả lớn của khung hình mới nhất — chỉ hiển thị, không ảnh hưởng vòng quét.
  const chinh = matChinh(khungKetQua.mats);
  const tenChinh = chinh ? (chinh.subjectName ?? (chinh.residentId ? tenDaBiet[chinh.residentId]?.ten : null) ?? null) : null;
  const canHoChinh = chinh ? (chinh.apartmentCode ?? (chinh.residentId ? tenDaBiet[chinh.residentId]?.canHo : null) ?? null) : null;
  const lapChinh = chinh ? laKhungLapChoQua(chinh) : false;

  /* ── Khung quanh mặt ── */
  // bbox tính theo pixel của ẢNH ĐÃ GỬI, còn ở đây là điểm của hộp xem trước. Xem trước của
  // CameraView phủ kín hộp (kiểu cover) nên quy đổi theo tỉ lệ LỚN hơn và trừ phần bị cắt hai bên;
  // camera trước hiện ảnh soi gương nên lật trục x.
  const khungMat = (() => {
    const { anhW, anhH, mats } = khungKetQua;
    if (!anhW || !anhH || !hop.w || !hop.h) return null;
    const tiLe = Math.max(hop.w / anhW, hop.h / anhH);
    const leX = (hop.w - anhW * tiLe) / 2;
    const leY = (hop.h - anhH * tiLe) / 2;
    return mats.map((m, i) => {
      const [x, y, w, h] = m.bbox;
      if (x === undefined || y === undefined || w === undefined || h === undefined) return null;
      const vw = w * tiLe;
      const vh = h * tiLe;
      const vx = mat === 'front' ? hop.w - (leX + x * tiLe) - vw : leX + x * tiLe;
      const vy = leY + y * tiLe;
      const lap = laKhungLapChoQua(m);
      const mau = lap ? MAU_DA_CHO_QUA : MAU[m.decision];
      const diem = `${lap ? NHAN_DA_CHO_QUA : NHAN[m.decision]} · ${(m.similarity * 100).toFixed(0)}%`;
      // Nhãn nằm trên khung, tụt xuống trong khung khi mặt sát mép trên.
      const nhanY = vy - 22 >= 0 ? vy - 22 : vy + 2;
      return <View key={i} pointerEvents="none" style={StyleSheet.absoluteFill}>
        <View style={{ position: 'absolute', left: vx, top: vy, width: vw, height: vh, borderWidth: 3, borderColor: mau }} />
        <Text numberOfLines={1} style={[s.nhanKhung, { left: vx, top: nhanY, backgroundColor: mau, maxWidth: hop.w - Math.max(0, vx) }]}>
          {m.reason ? `${diem} · ${m.reason}` : diem}
        </Text>
      </View>;
    });
  })();

  return (
    <Screen>
      <Text style={text.muted}>Hướng camera vào người ra vào. Máy gửi 2 khung hình mỗi giây; lượt nào máy chưa chắc thì bảo vệ tự chốt.</Text>
      <Button
        title={dangQuet ? 'Dừng quét' : 'Bắt đầu quét'}
        icon={dangQuet ? 'stop' : 'play'}
        variant={dangQuet ? 'secondary' : 'primary'}
        onPress={doiTrangThaiQuet}
        disabled={!!loiCamera || !quetDuoc || (chiXem && !dangQuet)}
      />

      {chiXem && <NgoaiCaBanner />}

      <Panel>
        {/* Cổng + chiều */}
        {gates.length > 0 && (
          <ChonMot label="Cổng" value={congChon} onChange={id => chonCong(id)}
            options={[...gates.map(g => ({ value: g.id, label: g.ten })), { value: '', label: 'Cổng khác (nhập tay)' }]} />
        )}

        {congChon ? (
          <Text style={[text.muted, quetDuoc && { color: colors.textSecondary }]}>
            {camCong?.loai === 'KIOSK'
              ? <>Webcam: <Text style={{ fontWeight: '700' }}>{camCong.ten}</Text> · {camCong.direction === 'OUT' ? 'Ra' : 'Vào'}</>
              : camCong ? 'Cổng này dùng camera IP — máy chủ tự quét.' : 'Cổng này chưa có camera.'}
          </Text>
        ) : null}

        {!congChon && (
          <Field label="Mã cổng" placeholder="CONG_CHINH" maxLength={50} autoCapitalize="characters"
            value={gate} onChangeText={v => setGate(v.toUpperCase())} />
        )}

        {!congChon && (
          <View style={{ gap: 6 }}>
            <Text style={s.label}>Chiều</Text>
            <Segmented value={direction} onChange={setDirection} options={[{ value: 'IN', label: 'Vào' }, { value: 'OUT', label: 'Ra' }]} />
          </View>
        )}

        <View style={s.trangThai}>
          <View style={[s.cham, { backgroundColor: dangQuet ? colors.success : colors.textMuted }]} />
          <Text style={text.muted}>{dangQuet ? 'Đang quét' : 'Đã dừng'}</Text>
        </View>

        {/* Khung hình + lớp vẽ */}
        <View style={s.stage} onLayout={(e: LayoutChangeEvent) => setHop({ w: e.nativeEvent.layout.width, h: e.nativeEvent.layout.height })}>
          {quyen?.granted && dangHien && !loiMoCamera && (
            <CameraView
              ref={camRef}
              style={StyleSheet.absoluteFill}
              facing={mat}
              animateShutter={false}
              pictureSize={coAnh}
              onCameraReady={() => {
                setSanSang(true);
                if (!coAnh) void chonCoAnh(camRef.current, BE_RONG_TOI_DA).then(setCoAnh);
              }}
              onMountError={() => setLoiMoCamera('Không mở được camera trên máy này.')}
            />
          )}
          {khungMat}
          {quyen?.granted && !loiMoCamera && (
            <Pressable style={s.lat} hitSlop={8} accessibilityLabel="Đổi camera trước/sau"
              onPress={() => { setSanSang(false); setCoAnh(undefined); setKhungKetQua(KHUNG_RONG); setMat(m => m === 'front' ? 'back' : 'front'); }}>
              <Ionicons name="camera-reverse-outline" size={22} color="#fff" />
            </Pressable>
          )}
          {loiCamera && (
            <View style={s.overlay} accessibilityRole="alert">
              <Ionicons name="videocam-off-outline" size={36} color="#fca5a5" />
              <Text style={{ color: '#fca5a5', textAlign: 'center' }}>{loiCamera}</Text>
              {quyen && !quyen.granted && (quyen.canAskAgain
                ? <Button title="Cấp quyền camera" variant="secondary" onPress={() => void xinQuyen()} />
                : <Button title="Mở Cài đặt" variant="secondary" onPress={() => void Linking.openSettings()} />)}
            </View>
          )}
        </View>

        {canhBao ? <Alert tone="danger">{canhBao}</Alert> : null}

        {/* Kết quả lớn của người đang đứng trước camera */}
        {chinh ? (
          <Verdict
            tone={lapChinh ? 'neutral' : TONE[chinh.decision]}
            icon={chinh.decision === 'DENIED' ? 'close-circle' : undefined}
            title={lapChinh ? NHAN_DA_CHO_QUA : NHAN[chinh.decision]}
            name={tenChinh ?? (chinh.residentId ? 'Cư dân (chưa tra được tên)' : 'Không rõ cư dân')}
            meta={[canHoChinh && `Căn hộ ${canHoChinh}`, lapChinh ? 'Vừa cho vào — không ghi lại, cửa không mở lại' : chinh.reason].filter(Boolean).join(' · ') || undefined}
            score={chinh.similarity}
          >
            {khungKetQua.mats.length > 1 && <Text style={verdictStyles.meta}>Khung hình có {khungKetQua.mats.length} khuôn mặt — đang hiện người gần camera nhất.</Text>}
          </Verdict>
        ) : dangQuet && !canhBao ? (
          <Verdict tone="neutral" compact icon="person-remove-outline" title="Chưa thấy khuôn mặt" meta="Đứng thẳng, nhìn vào camera." />
        ) : null}

        {/* Chú giải màu */}
        <View style={s.legend}>
          {(Object.keys(MAU) as FaceDecision[]).map(d => (
            <View key={d} style={s.trangThai}><View style={[s.o, { backgroundColor: MAU[d] }]} /><Text style={text.muted}>{NHAN[d]}</Text></View>
          ))}
        </View>
        <Text style={text.muted}>
          Lượt gần đây: {demTheoQuyetDinh('ALLOWED')} cho qua · {demTheoQuyetDinh('PENDING')} chờ chốt · {demTheoQuyetDinh('DENIED')} từ chối
        </Text>
      </Panel>

      {/* Nút mở cửa tay: mỗi cửa một nút, bấm là mở */}
      <BangMoCua doorId={congChon ? (doorCong?.id ?? null) : undefined} chiXem={chiXem} />

      {/* Đang chờ bảo vệ chốt */}
      <Panel
        title="Đang chờ bảo vệ chốt"
        icon="time-outline"
        style={dangCho.length > 0 ? { borderColor: colors.warning, borderWidth: 2 } : undefined}
        actions={<Badge tone={dangCho.length > 0 ? 'warning' : 'neutral'}>{dangCho.length}</Badge>}
      >
        {loiChot ? <Alert tone="danger">{loiChot}</Alert> : null}

        {dangCho.length === 0 ? (
          <EmptyState icon="checkmark-circle-outline" title="Không có lượt cần chốt" description="Lượt nào máy chưa đủ chắc chắn sẽ hiện ở đây kèm ảnh khuôn mặt." />
        ) : dangCho.map(p => {
          // Tên của chính lượt này; thiếu thì lấy tên đã tra được lần trước
          // của cùng cư dân — backend fail-soft nên lần này có thể trả null.
          const daNho = p.ket.residentId ? tenDaBiet[p.ket.residentId] : undefined;
          const ten = p.ket.subjectName ?? daNho?.ten ?? null;
          const canHo = p.ket.apartmentCode ?? daNho?.canHo ?? null;
          const daChuyenDi = (p.ket.residentStatus ?? daNho?.trangThai ?? null) === 'MOVED_OUT';
          const dangXuLy = dangChot === p.pendingId;
          return (
            <Verdict
              key={p.pendingId}
              compact
              tone={daChuyenDi ? 'deny' : 'pending'}
              icon={<AnhCatMat khung={p.khung} bbox={p.ket.bbox} />}
              title={daChuyenDi ? <View style={s.trangThai}><Ionicons name="warning" size={16} color={colors.danger} /><Text style={s.chuyenDi}>ĐÃ CHUYỂN ĐI</Text></View> : 'CHỜ CHỐT'}
              name={<Text style={[s.ten, !ten && s.mono]}>{ten ?? (p.ket.residentId ? p.ket.residentId.slice(0, 8) : 'Không rõ cư dân')}</Text>}
              meta={canHo ? `Căn hộ ${canHo}` : undefined}
              score={p.ket.similarity}
              actions={<>
                <Button style={{ flex: 1, backgroundColor: colors.success, borderColor: colors.success }} title="Cho vào" icon="checkmark"
                  loading={dangXuLy} disabled={dangXuLy || chiXem} onPress={() => void chot(p.pendingId, true)} />
                <Button style={{ flex: 1 }} variant="danger" title="Từ chối" icon="ban"
                  disabled={dangXuLy || chiXem} onPress={() => void chot(p.pendingId, false)} />
              </>}
            >
              {!ten && (
                <Text style={verdictStyles.meta}>
                  {p.ket.residentId ? 'Chưa tra được tên — đối chiếu bằng ảnh bên cạnh.' : 'Máy chưa khớp được với cư dân nào.'}
                </Text>
              )}
              {p.ket.reason ? <Text style={verdictStyles.meta}>{p.ket.reason}</Text> : null}
            </Verdict>
          );
        })}
      </Panel>

      {/* Nhật ký */}
      <Panel title="Nhật ký lượt quét" icon="time-outline">
        {nhatKy.length === 0 ? (
          <EmptyState icon="list-outline" title="Chưa có lượt quét nào" description="Bấm Bắt đầu quét; mỗi lượt đi qua được ghi một dòng." />
        ) : nhatKy.map(n => {
          // Backend không tra tên cho ALLOWED/DENIED, nên tên chỉ có khi một
          // lượt PENDING trước đó của cùng người đã tra được.
          const ten = n.residentId ? tenDaBiet[n.residentId]?.ten ?? null : null;
          const mau = n.decision === 'ALLOWED' ? colors.success : n.decision === 'PENDING' ? colors.warning : colors.danger;
          return (
            <View key={n.stt} style={s.log}>
              <Ionicons name={n.decision === 'ALLOWED' ? 'checkmark-circle' : n.decision === 'PENDING' ? 'time' : 'close-circle'} size={16} color={mau} />
              <Text style={text.muted}>{n.gio}</Text>
              <Text style={{ fontWeight: '700', color: mau }}>{NHAN[n.decision]}</Text>
              <Text numberOfLines={1} style={[{ flex: 1, color: colors.textSecondary }, !ten && s.mono]}>
                {ten ?? (n.residentId ? n.residentId.slice(0, 8) : 'Không rõ')}
              </Text>
              <Text style={text.muted}>{(n.similarity * 100).toFixed(0)}%</Text>
            </View>
          );
        })}
      </Panel>

      <View style={s.ghiChu}>
        <Ionicons name="scan-outline" size={16} color={colors.textMuted} />
        <Text style={[text.muted, { flex: 1, fontSize: 12 }]}>
          Đứng trước camera bao lâu cũng chỉ vào sổ <Text style={{ fontWeight: '700' }}>một dòng</Text> — máy chủ tính theo lượt đi qua, không theo khung hình. Rời khỏi camera một lúc rồi quay lại mới tính lượt mới. Riêng trường hợp bị từ chối rồi sau đó được cho qua thì ghi cả hai, vì đó là hai việc khác nhau.
        </Text>
      </View>
    </Screen>
  );
}

const MONO = Platform.select({ ios: 'Menlo', default: 'monospace' });

const s = StyleSheet.create({
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  trangThai: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  cham: { width: 8, height: 8, borderRadius: 4 },
  stage: { height: 420, borderRadius: radius.md, overflow: 'hidden', backgroundColor: '#0b0f14' },
  overlay: { position: 'absolute', left: 0, right: 0, top: 0, bottom: 0, alignItems: 'center', justifyContent: 'center', gap: space.md, padding: space.lg, backgroundColor: 'rgba(11,15,20,0.85)' },
  lat: { position: 'absolute', right: space.sm, bottom: space.sm, padding: space.sm, borderRadius: 999, backgroundColor: 'rgba(11,15,20,0.6)' },
  nhanKhung: { position: 'absolute', height: 20, lineHeight: 20, paddingHorizontal: 6, fontSize: 12, fontWeight: '600', color: '#0b0f14' },
  legend: { flexDirection: 'row', flexWrap: 'wrap', gap: space.md },
  o: { width: 12, height: 12, borderRadius: 3 },
  chuyenDi: { fontSize: 15, fontWeight: '800', color: colors.danger },
  ten: { fontSize: 16, fontWeight: '600', color: colors.text },
  mono: { fontFamily: MONO },
  log: { flexDirection: 'row', alignItems: 'center', gap: space.sm, paddingVertical: 6, borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
  ghiChu: { flexDirection: 'row', gap: space.sm, alignItems: 'flex-start' },
});
