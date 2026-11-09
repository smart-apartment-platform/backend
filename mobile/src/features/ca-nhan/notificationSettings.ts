import { apiFetch } from '../../api/client';

/** Cài đặt nhận thông báo của cư dân đang đăng nhập (residence-service, #2). */
export interface NotificationSettings {
  /** Nhận bản sao thông báo qua email. Thông báo khẩn cấp luôn được gửi. */
  emailEnabled: boolean;
}

export const notificationSettingsApi = {
  get: () => apiFetch<NotificationSettings>('/residence/resident/notification-settings'),

  update: (input: NotificationSettings) =>
    apiFetch<NotificationSettings>('/residence/resident/notification-settings', { method: 'PUT', body: input }),
};
