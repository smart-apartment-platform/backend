import { Alert } from '../ui';

/** Banner chung cho mọi màn hình bảo vệ khi ngoài ca (gateway khóa thao tác ghi ngoài ca trực). */
export function NgoaiCaBanner() {
  return (
    <Alert tone="warning" title="Ngoài ca trực — chỉ xem">
      Các thao tác ghi bị khóa cho tới khi bạn vào ca (khẩn cấp vẫn tiếp nhận được).
    </Alert>
  );
}
