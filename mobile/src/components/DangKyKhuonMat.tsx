import { useEffect, useMemo, useRef, useState } from 'react';
import { Linking, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { CameraView, useCameraPermissions, type CameraType } from 'expo-camera';
import { ApiError } from '../api/client';
import {
  facesApiFor,
  FaceEnrollError,
  ANH_TOI_THIEU,
  ANH_TOI_DA,
  type FaceEnrollResult,
  type FaceRejected,
} from '../api/faces';
import type { TepChon } from '../api/files';
import { Alert, Button, InfoRow, LoadingState, Panel, colors, confirm, radius, space, text } from '../ui';
import { CAC_BUOC, goiYGoc, type AnhChup, type GocCanChup, type PhanHoiChup } from '../features/thiet-bi/khuonMatBuoc';
import { BuocChup, KetQuaSoiThu } from '../features/thiet-bi/DangKyKhuonMatPhan';
import { chonCoAnh } from '../features/thiet-bi/camera';

/** Cạnh dài tối đa của ảnh chụp — đủ nét cho ai-service, không gửi nguyên ảnh 12MP. */
const CANH_TOI_DA = 1920;

/**
 * Đăng ký khuôn mặt cho cư dân bằng camera của máy.
 *
 * Luồng: xem trạng thái đã đăng ký → bật camera → chụp có hướng dẫn ba góc
 * (thẳng → trái → phải), mỗi tấm soi thử qua `/faces/check` trước khi nhận →
 * gửi lên residence-service (nó chuyển tiếp sang ai-service để trích đặc trưng).
 *
 * Camera chỉ chạy khi `<CameraView>` đang gắn: tắt xem trước, rời màn hay đăng ký xong
 * đều gỡ nó ra là camera tắt.
 *
 * Khác web: không đo độ sáng trực tiếp (RN không đọc được điểm ảnh của khung xem trước) —
 * máy chủ vẫn soi và báo "quá tối" ngay sau mỗi lần chụp.
 */
export function DangKyKhuonMat({ memberId }: { memberId?: string } = {}) {
  // Không có memberId → khuôn mặt của chính mình (/me) như cũ.
  const api = useMemo(() => facesApiFor(memberId), [memberId]);
  // Chủ hộ đăng ký thay thành viên: phải xác nhận đã được người đó đồng ý.
  const [daDongY, setDaDongY] = useState(false);
  // --- Trạng thái đã đăng ký (GET) ---
  const [trangThai, setTrangThai] = useState<FaceEnrollResult | null>(null);
  const [dangTai, setDangTai] = useState(true);
  const [loiTai, setLoiTai] = useState('');

  // --- Camera ---
  const [quyen, xinQuyen] = useCameraPermissions();
  const [moCamera, setMoCamera] = useState(false);
  const [sanSang, setSanSang] = useState(false);
  const [mat, setMat] = useState<CameraType>('front');
  const [coAnh, setCoAnh] = useState<string | undefined>();
  const [loiCamera, setLoiCamera] = useState('');
  const camRef = useRef<CameraView>(null);

  // --- Luồng chụp có hướng dẫn ---
  const [buocHienTai, setBuocHienTai] = useState(0);
  const [dangKiemTra, setDangKiemTra] = useState(false);
  const [phanHoi, setPhanHoi] = useState<PhanHoiChup | null>(null);

  // --- Ảnh đã chụp ---
  const [anhDaChup, setAnhDaChup] = useState<AnhChup[]>([]);
  const anhRef = useRef<AnhChup[]>([]);
  useEffect(() => { anhRef.current = anhDaChup; }, [anhDaChup]);
  const demId = useRef(0);

  // --- Gửi đăng ký (POST) ---
  const [dangGui, setDangGui] = useState(false);
  const [loiGui, setLoiGui] = useState('');
  const [ketQuaGui, setKetQuaGui] = useState<FaceEnrollResult | null>(null);
  const [anhBiLoai, setAnhBiLoai] = useState<FaceRejected[]>([]);
  /** Thu gọn sau khi đăng ký xong: tắt camera và giấu toàn bộ phần chụp. */
  const [daThuGon, setDaThuGon] = useState(false);

  // --- Xóa đăng ký (DELETE) ---
  const [dangXoa, setDangXoa] = useState(false);
  const [loiXoa, setLoiXoa] = useState('');
  const [thongBaoXoa, setThongBaoXoa] = useState('');

  // Tải trạng thái hiện tại khi vào mục
  useEffect(() => {
    let huy = false;
    api.getMine()
      .then(kq => { if (!huy) setTrangThai(kq); })
      .catch((err: unknown) => {
        if (!huy) setLoiTai(err instanceof ApiError ? err.detail : 'Không tải được trạng thái khuôn mặt.');
      })
      .finally(() => { if (!huy) setDangTai(false); });
    return () => { huy = true; };
  }, [api]);

  const doiLoi = (err: unknown) =>
    err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.';

  /** Kết quả lần gửi trước hết đúng ngay khi danh sách ảnh đổi — chỉ số `rejected` lệch theo. */
  const xoaKetQuaCu = () => {
    setKetQuaGui(null);
    setLoiGui('');
    setAnhBiLoai([]);
    setThongBaoXoa('');
  };

  // Ảnh xếp ĐÚNG THỨ TỰ BƯỚC: chỉ số `rejected[].index` của backend nhờ đó trỏ đúng bước nào hỏng.
  const anhTheoBuoc = CAC_BUOC.map(b => anhDaChup.find(a => a.goc === b.goc) ?? null);
  const anhTheoThuTu = anhTheoBuoc.filter((a): a is AnhChup => a !== null);
  const soAnh = anhTheoThuTu.length;
  // Yaw chính diện CỦA CHÍNH người này — CHỈ để xem độ lệch ở hai bước quay đầu, không dùng để quyết.
  const yawChinhDien = anhDaChup.find(a => a.goc === 'GIUA')?.yaw ?? null;

  /** Bật/tắt camera; lần đầu thì xin quyền. */
  const doiCamera = async () => {
    setLoiCamera('');
    if (moCamera) { setMoCamera(false); setSanSang(false); return; }
    const q = quyen?.granted ? quyen : await xinQuyen();
    if (!q.granted) {
      setLoiCamera(q.canAskAgain
        ? 'Bạn đã từ chối quyền dùng camera. Bấm Bật camera lần nữa để cấp lại.'
        : 'Ứng dụng chưa được cấp quyền camera. Hãy mở Cài đặt, cấp quyền camera rồi thử lại.');
      return;
    }
    setMoCamera(true);
  };

  /** Soi thử tấm vừa chụp; chỉ nhận khi ảnh dùng được VÀ đúng góc bước đang hướng dẫn. */
  const kiemTraRoiNhan = async (tep: TepChon, goc: GocCanChup) => {
    try {
      const kq = await api.check(tep);
      const so = { yaw: kq.yaw, angle: kq.angle, brightness: kq.brightness, quality: kq.quality };

      // `ok` chỉ nói về chất lượng ảnh, không nói gì về góc — đó là việc của giao diện.
      if (!kq.ok) {
        setPhanHoi({ goc, dat: false, thongBao: kq.reason ?? 'Ảnh không dùng được. Hãy chụp lại.', ...so });
        return;
      }
      if (kq.angle !== goc) {
        setPhanHoi({ goc, dat: false, thongBao: goiYGoc(goc, kq.angle), ...so });
        return;
      }

      // Nhận: thay luôn tấm cũ của đúng góc này (trường hợp chụp lại một bước đã xong).
      const id = demId.current++;
      setAnhDaChup(ds => [...ds.filter(a => a.goc !== goc), { id, goc, tep, yaw: kq.yaw }]);
      setPhanHoi({ goc, dat: true, thongBao: 'Đã nhận ảnh của bước này.', ...so });
      xoaKetQuaCu();

      // Nhảy tới bước còn thiếu đầu tiên; nếu đủ cả ba thì ở nguyên để người dùng tự chọn.
      const daCo = new Set<GocCanChup>(anhRef.current.map(a => a.goc));
      daCo.add(goc);
      const tiep = CAC_BUOC.findIndex(b => !daCo.has(b.goc));
      if (tiep >= 0) setBuocHienTai(tiep);
    } catch (err) {
      setPhanHoi({ goc, dat: false, thongBao: doiLoi(err), yaw: null, angle: null, brightness: null, quality: null });
    } finally {
      setDangKiemTra(false);
    }
  };

  const chupAnh = async () => {
    const cam = camRef.current;
    // Đang chờ /check thì không cho chụp tiếp — hai request chồng nhau sẽ trả về lộn xộn.
    if (!cam || dangKiemTra) return;
    // Chụp trước khi camera sẵn sàng sẽ lỗi hoặc ra ảnh đen.
    if (!sanSang) {
      setLoiCamera('Camera chưa sẵn sàng. Đợi khung hình hiện lên rồi bấm chụp.');
      return;
    }
    setLoiCamera('');

    const goc = CAC_BUOC[buocHienTai].goc;
    setDangKiemTra(true);
    setPhanHoi(null);
    try {
      const anh = await cam.takePictureAsync({ quality: 0.92, shutterSound: false });
      await kiemTraRoiNhan({ uri: anh.uri, name: 'kiem-tra.jpg', type: 'image/jpeg' }, goc);
    } catch {
      setDangKiemTra(false);
      setLoiCamera('Không chụp được ảnh. Hãy thử lại.');
    }
  };

  const chonBuoc = (i: number) => {
    setBuocHienTai(i);
    setPhanHoi(null);
    setLoiCamera('');
  };

  const xoaAnh = (id: number) => {
    const anh = anhDaChup.find(a => a.id === id);
    setAnhDaChup(ds => ds.filter(a => a.id !== id));
    if (anh) chonBuoc(CAC_BUOC.findIndex(b => b.goc === anh.goc));
    xoaKetQuaCu();
  };

  const guiDangKy = async () => {
    setDangGui(true);
    setLoiGui('');
    setKetQuaGui(null);
    setAnhBiLoai([]);
    setThongBaoXoa('');
    try {
      const kq = await api.enroll(anhTheoThuTu.map(a => a.tep));
      setKetQuaGui(kq);
      setTrangThai(kq);
      setAnhBiLoai(kq.rejected);
      // Đăng ký đã lưu xong, ảnh tạm hết việc — dọn luôn cho khỏi gửi lại nhầm.
      setAnhDaChup([]);
      setPhanHoi(null);
      setBuocHienTai(0);
      setMoCamera(false);
      setSanSang(false);
      setDaThuGon(true);
    } catch (err) {
      setLoiGui(doiLoi(err));
      // Giữ nguyên ảnh: 422 KHÔNG đụng đến đăng ký cũ, và người dùng cần chụp lại đúng
      // mấy góc bị loại chứ không phải làm lại từ đầu.
      if (err instanceof FaceEnrollError) setAnhBiLoai(err.rejected);
    } finally {
      setDangGui(false);
    }
  };

  /** Mở lại phần chụp sau khi đã thu gọn. Camera vẫn tắt, người dùng tự bật lại. */
  const moLaiChup = () => {
    setDaThuGon(false);
    setKetQuaGui(null);
    setAnhBiLoai([]);
    setLoiGui('');
  };

  const xoaDangKy = async () => {
    setDangXoa(true);
    setLoiXoa('');
    try {
      const { deleted } = await api.remove();
      setTrangThai({ enrolled: 0, rejected: [], qualityAvg: 0, enrolledAt: null });
      setKetQuaGui(null);
      setThongBaoXoa(`Đã xóa ${deleted} ảnh khuôn mặt khỏi hệ thống.`);
    } catch (err) {
      setLoiXoa(doiLoi(err));
    } finally {
      setDangXoa(false);
    }
  };

  const hoiRoiXoa = async () => {
    setLoiXoa('');
    setThongBaoXoa('');
    const ok = await confirm({
      title: 'Xóa đăng ký khuôn mặt?',
      message: `Xóa toàn bộ ${trangThai?.enrolled ?? 0} ảnh đã đăng ký? Sau khi xóa bạn không mở được cửa bằng khuôn mặt cho tới khi đăng ký lại.`,
      confirmText: 'Xóa hẳn',
      danger: true,
    });
    if (ok) await xoaDangKy();
  };

  const duBaGoc = soAnh === CAC_BUOC.length;
  const daDangKy = (trangThai?.enrolled ?? 0) > 0;
  const lyDoLoai = new Map(anhBiLoai.map(r => [r.index, r.reason]));
  const buoc = CAC_BUOC[buocHienTai];
  const tuChoiHan = quyen && !quyen.granted && !quyen.canAskAgain;

  return (
    <View style={{ gap: space.md }}>
      {/* Trạng thái đăng ký hiện tại */}
      <Panel title="Trạng thái đăng ký" icon="scan-outline">
        {dangTai && <LoadingState label="Đang tải trạng thái…" />}

        {loiTai ? <Alert tone="danger" title="Không tải được trạng thái">{loiTai}</Alert> : null}

        {!dangTai && !loiTai && trangThai && (
          <View style={{ gap: space.md }}>
            <View style={[s.verify, { backgroundColor: daDangKy ? colors.successLight : colors.warningLight }]}>
              <Ionicons name={daDangKy ? 'checkmark-circle' : 'warning-outline'} size={20} color={daDangKy ? colors.success : colors.warning} />
              <Text style={[text.strong, { color: daDangKy ? colors.success : colors.warning }]}>
                {daDangKy ? `Đã đăng ký ${trangThai.enrolled} ảnh` : 'Chưa đăng ký khuôn mặt'}
              </Text>
            </View>

            {daDangKy && trangThai.enrolledAt && (
              <InfoRow label="Đăng ký lúc" value={new Date(trangThai.enrolledAt).toLocaleString('vi-VN')} />
            )}
            {/* Chủ ý KHÔNG hiện qualityAvg ở đây: backend không lưu điểm chất lượng nên
                GET luôn trả 0.0, hiện ra người dùng sẽ tưởng ảnh của mình tệ. */}
            {!daDangKy && (
              <Text style={text.muted}>
                Đăng ký khuôn mặt để mở cửa bằng camera thay cho thẻ. Dùng camera của máy
                để chụp {ANH_TOI_THIEU}–{ANH_TOI_DA} ảnh.
              </Text>
            )}

            {thongBaoXoa ? <Alert tone="success">{thongBaoXoa}</Alert> : null}
            {loiXoa ? <Alert tone="danger">{loiXoa}</Alert> : null}

            {daDangKy && (
              <Button
                title={dangXoa ? 'Đang xóa…' : 'Xóa đăng ký khuôn mặt'}
                icon="trash-outline"
                variant="secondary"
                loading={dangXoa}
                onPress={() => void hoiRoiXoa()}
              />
            )}
          </View>
        )}
      </Panel>

      {/* Chụp ảnh — ba bước có hướng dẫn */}
      <Panel title="Chụp ảnh khuôn mặt" icon="camera-outline">
        {!daThuGon && (<>
          <Text style={text.muted}>
            Làm lần lượt <Text style={{ fontWeight: '700', color: colors.textSecondary }}>{CAC_BUOC.length} bước</Text>: nhìn thẳng,
            quay trái, quay phải — mỗi bước một ảnh, đúng {ANH_TOI_THIEU} ảnh tối thiểu hệ thống cần
            (hệ thống nhận tối đa {ANH_TOI_DA}). Mỗi tấm được máy chủ soi thử ngay, chỉ ảnh đạt mới
            được nhận. Hãy đứng nơi đủ sáng và chỉ có một mình bạn trong khung hình.
          </Text>

          {/* Khung xem trước */}
          <View style={s.camera}>
            {moCamera ? (
              <>
                <CameraView
                  ref={camRef}
                  style={StyleSheet.absoluteFill}
                  facing={mat}
                  animateShutter={false}
                  pictureSize={coAnh}
                  onCameraReady={() => {
                    setSanSang(true);
                    if (!coAnh) void chonCoAnh(camRef.current, CANH_TOI_DA).then(setCoAnh);
                  }}
                  onMountError={() => { setLoiCamera('Không bật được camera. Hãy kiểm tra lại quyền truy cập rồi thử lại.'); setMoCamera(false); }}
                />
                {/* Nhắc việc đang phải làm, ngay trên khung hình cho khỏi phải nhìn đi chỗ khác */}
                <View style={s.cameraStep}>
                  <Ionicons name={buoc.icon} size={22} color="#fff" />
                  <Text style={s.cameraStepText}>Bước {buocHienTai + 1}/{CAC_BUOC.length} — {buoc.nhan}</Text>
                </View>
                {/* Vùng giữa: chỉ cho người dùng biết phải đưa mặt vào đâu */}
                <View pointerEvents="none" style={s.zone} />
                <Pressable style={s.lat} hitSlop={8} accessibilityLabel="Đổi camera trước/sau"
                  onPress={() => { setSanSang(false); setCoAnh(undefined); setMat(m => m === 'front' ? 'back' : 'front'); }}>
                  <Ionicons name="camera-reverse-outline" size={22} color="#fff" />
                </Pressable>
              </>
            ) : (
              <View style={s.cameraOff}>
                <Ionicons name="videocam-off-outline" size={36} color="#cbd5e1" />
                <Text style={{ color: '#cbd5e1', textAlign: 'center' }}>Camera đang tắt — bấm “Bật camera” để bắt đầu</Text>
              </View>
            )}
          </View>

          {/* Hướng dẫn chữ to của bước đang làm */}
          <View style={s.guide}>
            <Ionicons name={buoc.icon} size={28} color={colors.primary} />
            <View style={{ flex: 1 }}>
              <Text style={text.h2}>{buoc.nhan}</Text>
              <Text style={text.muted}>{buoc.huongDan}</Text>
            </View>
          </View>

          {loiCamera ? (
            <Alert tone="danger" action={tuChoiHan ? <Button title="Mở Cài đặt" variant="secondary" onPress={() => void Linking.openSettings()} /> : undefined}>
              {loiCamera}
            </Alert>
          ) : null}

          <View style={s.actions}>
            <Button
              style={{ flex: 1 }}
              title={moCamera ? 'Tắt camera' : 'Bật camera'}
              icon={moCamera ? 'videocam-off-outline' : 'videocam-outline'}
              variant="secondary"
              onPress={() => void doiCamera()}
            />
            <Button
              style={{ flex: 1 }}
              title={dangKiemTra ? 'Đang kiểm tra…' : `Chụp bước ${buocHienTai + 1}`}
              icon="camera"
              loading={dangKiemTra}
              disabled={!moCamera || dangKiemTra}
              onPress={() => void chupAnh()}
            />
          </View>

          {/* Kết quả soi thử tấm vừa chụp */}
          {phanHoi && <KetQuaSoiThu phanHoi={phanHoi} yawChinhDien={yawChinhDien} />}

          {/* Ba bước: bấm vào bước bất kỳ để chụp lại bước đó */}
          <View style={{ gap: space.sm }}>
            <View style={s.stepsHead}>
              <Text style={[text.body, { fontWeight: '500', color: colors.textSecondary }]}>Đã đạt: {soAnh}/{CAC_BUOC.length} góc</Text>
              {!duBaGoc && <Text style={text.muted}>còn thiếu {CAC_BUOC.length - soAnh} góc</Text>}
            </View>
            {CAC_BUOC.map((b, i) => {
              const anh = anhTheoBuoc[i];
              return (
                <BuocChup
                  key={b.goc}
                  buoc={b}
                  so={i + 1}
                  anh={anh}
                  dangLam={i === buocHienTai}
                  lyDo={anh ? lyDoLoai.get(anhTheoThuTu.indexOf(anh)) : undefined}
                  onChon={() => chonBuoc(i)}
                  onXoa={() => { if (anh) xoaAnh(anh.id); }}
                />
              );
            })}
          </View>
        </>)}

        {/* Kết quả gửi */}
        {loiGui ? (
          <Alert tone="danger" title={loiGui}>
            {daDangKy
              ? 'Đăng ký cũ của bạn VẪN CÒN NGUYÊN, không mất gì cả.'
              : 'Chưa có ảnh nào được lưu.'}
            {anhBiLoai.length > 0 && ' Hãy chụp lại những bước bị đánh dấu đỏ.'}
          </Alert>
        ) : null}

        {ketQuaGui && (
          <Alert tone="success" title={`Đăng ký thành công ${ketQuaGui.enrolled} ảnh.`}>
            Chất lượng trung bình: {ketQuaGui.qualityAvg.toFixed(4)}
          </Alert>
        )}

        {anhBiLoai.length > 0 && (
          <Alert tone="warning" title={`${anhBiLoai.length} ảnh bị loại:`}>
            {/* Ảnh gửi đi theo đúng thứ tự bước nên `index` trỏ thẳng về bước tương ứng. */}
            {anhBiLoai.map(r => `• Bước ${r.index + 1}${CAC_BUOC[r.index] ? ` · ${CAC_BUOC[r.index].nhan}` : ''}: ${r.reason}`).join('\n')}
          </Alert>
        )}

        {daThuGon ? (
          <Button title="Đăng ký lại khuôn mặt" icon="scan-outline" variant="secondary" onPress={moLaiChup} />
        ) : (
          <>
            {memberId && (
              <Pressable style={s.consent} onPress={() => setDaDongY(v => !v)} accessibilityRole="checkbox" accessibilityState={{ checked: daDongY }}>
                <Ionicons name={daDongY ? 'checkbox' : 'square-outline'} size={22} color={colors.primary} />
                <Text style={[text.body, { flex: 1 }]}>Tôi xác nhận đã được thành viên đồng ý</Text>
              </Pressable>
            )}
            <Button
              title={dangGui ? `Đang gửi ${soAnh} ảnh…` : `${daDangKy ? 'Đăng ký lại' : 'Gửi đăng ký'} (${soAnh} ảnh)`}
              icon="scan-outline"
              loading={dangGui}
              disabled={!duBaGoc || soAnh < ANH_TOI_THIEU || dangGui || (!!memberId && !daDongY)}
              onPress={() => void guiDangKy()}
            />
          </>
        )}
      </Panel>
    </View>
  );
}

const s = StyleSheet.create({
  verify: { flexDirection: 'row', alignItems: 'center', gap: space.sm, padding: space.md, borderRadius: radius.md },
  camera: { height: 360, borderRadius: radius.md, overflow: 'hidden', backgroundColor: '#0b0f14' },
  cameraOff: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: space.sm, padding: space.lg },
  cameraStep: { position: 'absolute', left: space.sm, right: space.sm, top: space.sm, flexDirection: 'row', alignItems: 'center', gap: space.sm, padding: space.sm, borderRadius: radius.sm, backgroundColor: 'rgba(11,15,20,0.6)' },
  cameraStepText: { color: '#fff', fontWeight: '700', fontSize: 15 },
  zone: { position: 'absolute', left: '25%', top: '25%', width: '50%', height: '50%', borderWidth: 2, borderColor: 'rgba(255,255,255,0.7)', borderStyle: 'dashed', borderRadius: radius.md },
  lat: { position: 'absolute', right: space.sm, bottom: space.sm, padding: space.sm, borderRadius: 999, backgroundColor: 'rgba(11,15,20,0.6)' },
  guide: { flexDirection: 'row', alignItems: 'center', gap: space.md, padding: space.md, borderRadius: radius.md, backgroundColor: colors.primaryLight },
  actions: { flexDirection: 'row', gap: space.sm },
  stepsHead: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  consent: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
});
