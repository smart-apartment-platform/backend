-- Resident portal: dữ liệu do cư dân tạo hoặc do ban quản lý phát hành.
-- Mọi bảng nghiệp vụ đều có user_id/apartment_code để service tự scope dữ liệu.

CREATE TABLE resident_vehicle (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    apartment_code VARCHAR(20) NOT NULL,
    vehicle_type VARCHAR(30) NOT NULL,
    brand VARCHAR(80),
    license_plate VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT resident_vehicle_status_check CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT resident_vehicle_plate_unique UNIQUE (license_plate)
);
CREATE INDEX idx_resident_vehicle_user ON resident_vehicle (user_id, created_at DESC);

CREATE TABLE resident_visitor (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    apartment_code VARCHAR(20) NOT NULL,
    visitor_name VARCHAR(120) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    visit_date DATE NOT NULL,
    purpose VARCHAR(120) NOT NULL,
    access_code VARCHAR(40) NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT resident_visitor_status_check CHECK (status IN ('PENDING', 'APPROVED', 'USED', 'CANCELLED', 'REJECTED'))
);
CREATE INDEX idx_resident_visitor_user_date ON resident_visitor (user_id, visit_date DESC);

CREATE TABLE resident_service_request (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    apartment_code VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL,
    category VARCHAR(60) NOT NULL,
    detail TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'NEW',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT resident_request_status_check CHECK (status IN ('NEW', 'PROCESSING', 'DONE', 'CANCELLED'))
);
CREATE INDEX idx_resident_request_user_created ON resident_service_request (user_id, created_at DESC);

CREATE TABLE resident_notification (
    id UUID PRIMARY KEY,
    audience VARCHAR(20) NOT NULL,
    user_id UUID,
    apartment_code VARCHAR(20),
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    type VARCHAR(40) NOT NULL DEFAULT 'GENERAL',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT resident_notification_audience_check CHECK (audience IN ('GENERAL', 'PERSONAL')),
    CONSTRAINT resident_notification_target_check CHECK (
        (audience = 'GENERAL' AND user_id IS NULL) OR
        (audience = 'PERSONAL' AND user_id IS NOT NULL)
    )
);
CREATE INDEX idx_resident_notification_target ON resident_notification (user_id, apartment_code, created_at DESC);

CREATE TABLE resident_notification_read (
    notification_id UUID NOT NULL REFERENCES resident_notification(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    read_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (notification_id, user_id)
);

CREATE TABLE facility (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500),
    location VARCHAR(120),
    open_time TIME NOT NULL,
    close_time TIME NOT NULL,
    booking_required BOOLEAN NOT NULL DEFAULT TRUE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT facility_time_check CHECK (open_time < close_time)
);

CREATE TABLE facility_booking (
    id UUID PRIMARY KEY,
    facility_id UUID NOT NULL REFERENCES facility(id),
    user_id UUID NOT NULL,
    apartment_code VARCHAR(20) NOT NULL,
    booking_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT facility_booking_status_check CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED')),
    CONSTRAINT facility_booking_time_check CHECK (start_time < end_time)
);
CREATE INDEX idx_facility_booking_user ON facility_booking (user_id, booking_date DESC);
CREATE INDEX idx_facility_booking_slot ON facility_booking (facility_id, booking_date, start_time, end_time);
