import { useState, type Dispatch, type SetStateAction } from 'react';
import { Alert as RNAlert, Text, View } from 'react-native';
import * as ImagePicker from 'expo-image-picker';
import { ApiError } from '../../api/client';
import type { TepChon } from '../../api/files';
import { residentsApi, type CccdOcrResult, type ResidentProfile } from '../../api/residents';
import { Alert, Button, LoadingState, Panel, space, text, toast } from '../../ui';
import { CccdImagePicker, ThongTinCccdDaXacThuc, ThongTinDong, TrangThaiXacThuc, TruongVanBanOcr } from './ProfileCccd';
import { chuanHoaKetQuaOcr, formatDate, mapGioiTinh } from './profileCccdHelpers';

const LOAI_ANH = ['image/jpeg', 'image/png', 'image/webp'];

const doiLoi = (err: unknown) => err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.';

/** Hỏi chụp ảnh hay chọn từ thư viện (thay `<input type=file capture>` của web). */
function hoiNguonAnh(): Promise<'camera' | 'library' | null> {
  return new Promise(resolve => {
    RNAlert.alert('Ảnh CCCD', undefined, [
      { text: 'Chụp ảnh', onPress: () => resolve('camera') },
      { text: 'Chọn từ thư viện', onPress: () => resolve('library') },
      { text: 'Hủy', style: 'cancel', onPress: () => resolve(null) },
    ], { cancelable: true, onDismiss: () => resolve(null) });
  });
}

/**
 * Tab "Xác thực CCCD" của ProfilePage web: chọn ảnh 2 mặt → OCR → cư dân kiểm tra/sửa → xác nhận.
 * Hồ sơ cư dân do màn cha nạp và giữ (dùng chung với phần thông tin chung).
 */
export function XacThucCccd({ hoSoCuDan, setHoSoCuDan, dangTaiHoSo, loiHoSo, onThuLai }: {
  hoSoCuDan: ResidentProfile | null;
  setHoSoCuDan: Dispatch<SetStateAction<ResidentProfile | null>>;
  dangTaiHoSo: boolean;
  loiHoSo: string;
  onThuLai: () => void;
}) {
  const [ketQuaOcr, setKetQuaOcr] = useState<CccdOcrResult | null>(null);
  const [dangOcr, setDangOcr] = useState(false);
  const [loiOcr, setLoiOcr] = useState('');
  const [dangXacNhan, setDangXacNhan] = useState(false);
  const [loiXacNhan, setLoiXacNhan] = useState('');
  const [fileMatTruoc, setFileMatTruoc] = useState<TepChon | null>(null);
  const [fileMatSau, setFileMatSau] = useState<TepChon | null>(null);

  const chonFile = async (mat: 'front' | 'back') => {
    const nguon = await hoiNguonAnh();
    if (!nguon) return;
    const opts: ImagePicker.ImagePickerOptions = {
      mediaTypes: 'images', quality: 0.8,
      // iOS: đổi HEIC sang JPEG để backend đọc được.
      preferredAssetRepresentationMode: ImagePicker.UIImagePickerPreferredAssetRepresentationMode.Compatible,
    };
    let kq: ImagePicker.ImagePickerResult;
    if (nguon === 'camera') {
      const quyen = await ImagePicker.requestCameraPermissionsAsync();
      if (!quyen.granted) { setLoiOcr('Cần quyền máy ảnh để chụp CCCD.'); return; }
      kq = await ImagePicker.launchCameraAsync(opts);
    } else {
      kq = await ImagePicker.launchImageLibraryAsync(opts);
    }
    if (kq.canceled || !kq.assets[0]) return;
    const a = kq.assets[0];
    const type = a.mimeType ?? 'image/jpeg';
    if (!LOAI_ANH.includes(type)) { setLoiOcr('Chỉ chấp nhận file hình ảnh JPG, PNG hoặc WebP.'); return; }
    if (a.fileSize != null && a.fileSize > 5 * 1024 * 1024) { setLoiOcr('Mỗi ảnh CCCD không được lớn hơn 5 MB.'); return; }

    setKetQuaOcr(null);
    setLoiOcr('');
    const tep: TepChon = { uri: a.uri, name: a.fileName ?? `cccd-${mat}.${type.split('/')[1]}`, type, size: a.fileSize };
    if (mat === 'front') setFileMatTruoc(tep); else setFileMatSau(tep);
  };

  const lamLaiCccd = () => {
    setKetQuaOcr(null);
    setFileMatTruoc(null);
    setFileMatSau(null);
    setLoiOcr('');
    setLoiXacNhan('');
  };

  const guiOcrCccd = async () => {
    if (!fileMatTruoc || !fileMatSau) {
      setLoiOcr('Vui lòng chọn đủ ảnh mặt trước và mặt sau CCCD.');
      return;
    }
    setDangOcr(true);
    setLoiOcr('');
    setKetQuaOcr(null);
    try {
      const result = await residentsApi.verifyCccd(fileMatTruoc, fileMatSau);
      // Chỉ chuẩn hóa lỗi trình bày do OCR (khoảng trắng/dấu câu), không tự
      // đoán lại tên địa danh để tránh ghi sai dữ liệu CCCD.
      setKetQuaOcr(chuanHoaKetQuaOcr(result));
      setHoSoCuDan(p => p ? { ...p, verificationStatus: 'PENDING_VERIFICATION' } : p);
    } catch (err) {
      setLoiOcr(doiLoi(err));
      setHoSoCuDan(p => p ? { ...p, verificationStatus: 'VERIFICATION_FAILED' } : p);
    } finally {
      setDangOcr(false);
    }
  };

  const suaVanBanOcr = (field: 'hometown' | 'address', value: string) => {
    setKetQuaOcr(prev => prev ? { ...prev, [field]: value } : prev);
  };

  const boSungMatSauCccd = () => {
    lamLaiCccd();
    setHoSoCuDan(prev => prev ? { ...prev, verificationStatus: 'NOT_VERIFIED' } : prev);
  };

  const xacNhanThongTin = async () => {
    if (!ketQuaOcr) return;
    setDangXacNhan(true);
    setLoiXacNhan('');
    try {
      const capNhat = await residentsApi.confirmCccd({
        citizenId: ketQuaOcr.citizenId ?? '',
        fullName: ketQuaOcr.fullName ?? '',
        dateOfBirth: ketQuaOcr.dateOfBirth ?? null,
        gender: ketQuaOcr.gender ?? null,
        nationality: ketQuaOcr.nationality ?? null,
        hometown: ketQuaOcr.hometown ?? null,
        address: ketQuaOcr.address ?? null,
        issueDate: ketQuaOcr.issueDate ?? null,
        expiryDate: ketQuaOcr.expiryDate ?? null,
      });
      setHoSoCuDan(capNhat);
      lamLaiCccd();
      toast('Xác thực CCCD thành công!');
    } catch (err) {
      setLoiXacNhan(doiLoi(err));
    } finally {
      setDangXacNhan(false);
    }
  };

  return (
    <>
      {dangTaiHoSo && <LoadingState label="Đang tải hồ sơ cư dân…" />}

      {loiHoSo ? (
        <Alert tone="danger" title="Không tải được hồ sơ cư dân"
          action={<Button variant="secondary" icon="refresh" title="Thử lại" onPress={onThuLai} />}>
          {loiHoSo}
        </Alert>
      ) : null}

      {hoSoCuDan && <>
        <Panel title="Trạng thái xác thực" icon="shield-checkmark-outline">
          <TrangThaiXacThuc status={hoSoCuDan.verificationStatus} />
          <View>
            <ThongTinDong label="Căn hộ" value={`${hoSoCuDan.block} - ${hoSoCuDan.apartmentCode}`} />
            <ThongTinDong label="Số CCCD đăng ký" value={hoSoCuDan.idCard} />
            {hoSoCuDan.verifiedAt && (
              <ThongTinDong label="Xác thực lúc" value={new Date(hoSoCuDan.verifiedAt).toLocaleString('vi-VN')} />
            )}
          </View>
        </Panel>

        {hoSoCuDan.verificationStatus === 'VERIFIED' ? (
          <ThongTinCccdDaXacThuc profile={hoSoCuDan} onReverify={!hoSoCuDan.issueDate ? boSungMatSauCccd : undefined} />
        ) : (
          <Panel title="Xác thực bằng CCCD" icon="card-outline">
            {!ketQuaOcr && <>
              <Text style={text.muted}>
                Chụp hoặc chọn ảnh <Text style={{ fontWeight: '700' }}>hai mặt</Text> CCCD gắn chip, rõ nét, không lóa. Mỗi ảnh tối đa 5 MB.
              </Text>
              <View style={{ flexDirection: 'row', gap: space.sm }}>
                <CccdImagePicker label="Mặt trước CCCD" hint="Thông tin cá nhân, quê quán, nơi thường trú"
                  preview={fileMatTruoc?.uri ?? null} onPress={() => void chonFile('front')} />
                <CccdImagePicker label="Mặt sau CCCD" hint="Ngày cấp và ngày hết hạn"
                  preview={fileMatSau?.uri ?? null} onPress={() => void chonFile('back')} />
              </View>

              {loiOcr ? <Alert tone="danger">{loiOcr}</Alert> : null}

              <Button
                icon="chevron-forward"
                title={dangOcr ? 'Đang nhận diện CCCD…' : 'Nhận diện CCCD'}
                loading={dangOcr}
                disabled={!fileMatTruoc || !fileMatSau}
                onPress={() => void guiOcrCccd()}
              />
            </>}

            {/* Kết quả OCR để cư dân kiểm tra */}
            {ketQuaOcr && <>
              <Alert tone="info" title="Kiểm tra thông tin trước khi xác nhận">
                OCR có thể nhận diện sai một vài ký tự. Bạn có thể sửa trực tiếp quê quán và nơi thường trú trước khi xác nhận.
              </Alert>
              <View>
                <ThongTinDong label="Số CCCD" value={ketQuaOcr.citizenId} />
                <ThongTinDong label="Họ và tên" value={ketQuaOcr.fullName} />
                <ThongTinDong label="Ngày sinh" value={formatDate(ketQuaOcr.dateOfBirth)} />
                <ThongTinDong label="Giới tính" value={mapGioiTinh(ketQuaOcr.gender)} />
                <ThongTinDong label="Quốc tịch" value={ketQuaOcr.nationality} />
                <TruongVanBanOcr label="Quê quán" value={ketQuaOcr.hometown} onChange={v => suaVanBanOcr('hometown', v)} />
                <TruongVanBanOcr label="Nơi thường trú" value={ketQuaOcr.address} onChange={v => suaVanBanOcr('address', v)} />
                <ThongTinDong label="Ngày cấp" value={formatDate(ketQuaOcr.issueDate)} />
                <ThongTinDong label="Ngày hết hạn" value={formatDate(ketQuaOcr.expiryDate)} />
              </View>

              {loiXacNhan ? <Alert tone="danger">{loiXacNhan}</Alert> : null}

              <View style={{ flexDirection: 'row', gap: space.sm }}>
                <Button style={{ flex: 1 }} variant="secondary" icon="refresh" title="Quét lại"
                  disabled={!fileMatTruoc || !fileMatSau || dangOcr || dangXacNhan} onPress={() => void guiOcrCccd()} />
                <Button style={{ flex: 1 }} variant="secondary" title="Chụp lại" disabled={dangOcr || dangXacNhan} onPress={lamLaiCccd} />
              </View>
              <Button icon="checkmark-circle-outline" title={dangXacNhan ? 'Đang xác nhận…' : 'Xác nhận thông tin'}
                loading={dangXacNhan} onPress={() => void xacNhanThongTin()} />
            </>}
          </Panel>
        )}
      </>}
    </>
  );
}
