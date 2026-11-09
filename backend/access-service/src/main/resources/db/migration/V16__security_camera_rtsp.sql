-- Camera an ninh xem truc tiep qua go2rtc: URL RTSP day du (co mat khau), null = chua cau hinh.
ALTER TABLE security_camera ADD COLUMN rtsp_url VARCHAR(300);
