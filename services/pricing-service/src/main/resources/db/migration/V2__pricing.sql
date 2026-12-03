-- Tuần 7: giá của pricing-service.
-- Tiền luôn là SỐ NGUYÊN ở đơn vị nhỏ nhất của tiền tệ (đồng với VND, cent với USD): xem ADR 0005.
-- Dùng TIMESTAMPTZ cho thời điểm; DATE cho ngày (đêm).

-- Một "rate plan" = một cách bán một loại phòng: giá gốc mỗi đêm và chính sách hủy.
-- Mỗi loại phòng có sẵn MỘT rate plan mặc định (tạo khi nhận sự kiện RoomTypeCreated); host có thể thêm rate plan khác
-- (ví dụ "Không hoàn tiền" rẻ hơn).
CREATE TABLE rate_plan (
    id                  UUID         PRIMARY KEY,
    room_type_id        UUID         NOT NULL,
    property_id         UUID         NOT NULL,
    name                VARCHAR(100) NOT NULL,
    base_amount_minor   BIGINT       NOT NULL CHECK (base_amount_minor BETWEEN 0 AND 1000000000000),
    currency            VARCHAR(3)   NOT NULL,
    cancellation_policy VARCHAR(20)  NOT NULL
        CHECK (cancellation_policy IN ('NON_REFUNDABLE', 'FLEXIBLE', 'MODERATE', 'STRICT')),
    is_default          BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_rate_plan_room_type ON rate_plan (room_type_id);
CREATE INDEX idx_rate_plan_property  ON rate_plan (property_id);
-- Mỗi loại phòng chỉ có tối đa MỘT rate plan mặc định
CREATE UNIQUE INDEX uq_rate_plan_default ON rate_plan (room_type_id) WHERE is_default;

-- Giá riêng cho từng đêm (ví dụ đêm Noel đắt hơn). Đêm nào không có dòng ở đây thì dùng base_amount_minor của rate plan.
CREATE TABLE daily_rate (
    rate_plan_id UUID   NOT NULL REFERENCES rate_plan (id) ON DELETE CASCADE,
    night        DATE   NOT NULL,
    amount_minor BIGINT NOT NULL CHECK (amount_minor BETWEEN 0 AND 1000000000000),
    PRIMARY KEY (rate_plan_id, night)
);

-- Quy tắc giá của một rate plan. percent_basis_points: 1 basis point là 0,01%, nên 2000 là 20%.
--   WEEKEND  : phụ thu (dương) hoặc giảm (âm) cho đêm thứ Sáu và thứ Bảy
--   SEASON   : phụ thu hoặc giảm cho các đêm từ valid_from đến valid_to (tính cả hai đầu)
--   LONG_STAY: GIẢM giá (số dương) khi ở từ min_nights đêm trở lên
-- priority nhỏ chạy trước.
CREATE TABLE price_rule (
    id                   UUID        PRIMARY KEY,
    rate_plan_id         UUID        NOT NULL REFERENCES rate_plan (id) ON DELETE CASCADE,
    type                 VARCHAR(20) NOT NULL CHECK (type IN ('WEEKEND', 'SEASON', 'LONG_STAY')),
    priority             INT         NOT NULL CHECK (priority BETWEEN 0 AND 1000),
    percent_basis_points INT         NOT NULL,
    min_nights           INT,
    valid_from           DATE,
    valid_to             DATE,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Database tự kiểm tra "hình dạng" của từng loại quy tắc: dữ liệu sai không thể lọt vào dù code có lỗi
    CONSTRAINT ck_price_rule_shape CHECK (
        (type = 'WEEKEND'
            AND min_nights IS NULL AND valid_from IS NULL AND valid_to IS NULL
            AND percent_basis_points BETWEEN -9999 AND 1000000)
        OR (type = 'SEASON'
            AND min_nights IS NULL AND valid_from IS NOT NULL AND valid_to IS NOT NULL AND valid_from <= valid_to
            AND percent_basis_points BETWEEN -9999 AND 1000000)
        OR (type = 'LONG_STAY'
            AND min_nights >= 2 AND valid_from IS NULL AND valid_to IS NULL
            AND percent_basis_points BETWEEN 1 AND 9999)
    )
);
CREATE INDEX idx_price_rule_plan ON price_rule (rate_plan_id, priority, created_at, id);

-- Ghi nhớ loại phòng của host nào (từ sự kiện RoomTypeCreated có hostId), để kiểm tra quyền khi host sửa giá.
CREATE TABLE room_type_owner (
    room_type_id UUID        PRIMARY KEY,
    property_id  UUID        NOT NULL,
    host_id      UUID        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- "Hộp thư chờ" để GOM các thay đổi giá: mỗi khách sạn tối đa một dòng.
-- Mỗi lần giá đổi chỉ ghi (hoặc làm mới) dòng của khách sạn đó; một job định kỳ thấy dòng nào thì phát MỘT sự kiện
-- PriceChanged rồi xóa dòng. Host sửa giá 50 lần trong 5 giây vẫn chỉ ra một sự kiện.
CREATE TABLE price_change_pending (
    property_id UUID        PRIMARY KEY,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
