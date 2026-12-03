# ADR 0005: Tính giá bằng số nguyên, quy tắc có ưu tiên, báo giá lưu Redis

- Trạng thái: chấp nhận
- Ngày: 07/12/2026 (tuần 7)

## Bối cảnh

Giá hiện ra trên màn hình phải khớp từng đồng với hóa đơn. Giá chịu ảnh hưởng của nhiều quy tắc chồng nhau (cuối tuần, mùa cao điểm, ở lâu),
và khách phải đặt phòng đúng giá đã thấy dù host đổi giá trong lúc khách đang thanh toán.

## Quyết định

### 1. Tiền là số nguyên ở đơn vị nhỏ nhất của tiền tệ; phần trăm là "basis points"

Không dùng số thực (`double`, `float`): 0,1 + 0,2 không bằng 0,3 trong máy tính, và sai số nhỏ nhân lên theo số đêm và số phòng.
Giá lưu `BIGINT` (đồng với VND, cent với USD). Phần trăm là số nguyên basis points (1 basis point là 0,01%).
Làm tròn **nửa lên** ở đơn vị nhỏ nhất, sau mỗi bước. Phép nhân dùng `Math.multiplyExact` để tràn số thì báo lỗi to thay vì sai lặng lẽ.

### 2. Mỗi quy tắc là một lớp, bộ tính giá là hàm thuần

`PriceRule` là interface; `WeekendSurchargeRule`, `SeasonRule`, `LongStayDiscountRule` mỗi loại một lớp.
`PricingEngine` nhận kỳ lưu trú, giá gốc và danh sách quy tắc rồi trả giá từng đêm, không đọc giờ hệ thống và không truy cập database,
nên cùng đầu vào luôn cho cùng kết quả và test chạy trong mili-giây.

**Thứ tự áp:** ưu tiên (`priority`) nhỏ chạy trước; bằng nhau thì giữ thứ tự đầu vào (sắp xếp ổn định) và database trả về theo `(priority, created_at, id)`.
Thứ tự có ý nghĩa thật vì mỗi bước làm tròn (ví dụ 101 với +50% rồi -50% ra 76, đảo thứ tự ra 77).

**Nhóm loại trừ:** các quy tắc `SEASON` loại trừ nhau, các quy tắc `LONG_STAY` loại trừ nhau; với mỗi đêm chỉ quy tắc ưu tiên cao nhất trong nhóm được áp.
Nhờ vậy host đặt "Tết +50%" chồng lên "mùa hè +20%" thì các đêm Tết là +50%, không phải +70% hay +80%. `WEEKEND` cộng dồn với mọi thứ.

### 3. Báo giá là bản ghi bất biến trong Redis với TTL 15 phút

Báo giá lưu nguyên (giá từng đêm, thuế, phí, chính sách hủy) trong Redis. Booking-service lấy lại bằng `quoteId` và đặt phòng **đúng** giá này,
không tính lại. Hết TTL thì Redis tự xóa; không có job dọn dẹp. Hết hạn và chưa từng có trả về như nhau (404), vì không cần và không thể phân biệt.

Redis thay vì PostgreSQL: dữ liệu ngắn hạn, không cần lưu vĩnh viễn; TTL có sẵn; không làm bảng phình theo số lần khách xem giá.
Đánh đổi: Redis mất dữ liệu thì khách phải xin báo giá lại (chấp nhận được).

### 4. `PriceChanged` gom theo khách sạn bằng "hộp thư chờ"

Mỗi lần giá đổi chỉ ghi (hoặc làm mới) MỘT dòng của khách sạn trong `price_change_pending`.
Một job chạy mỗi 5 giây lấy các dòng đang chờ (`FOR UPDATE SKIP LOCKED`), phát đúng MỘT sự kiện cho mỗi khách sạn qua outbox rồi xóa dòng, tất cả trong một transaction.
Host sửa giá 50 lần trong vài giây vẫn chỉ ra một sự kiện, nên search-service không bị bão sự kiện.
`SKIP LOCKED` cho phép chạy nhiều bản service mà không cần ShedLock, vì việc chia các khách sạn cho từng bản đã nằm trong câu SQL.

Sự kiện mang `priceFromMinor` = giá một đêm thấp nhất (giá gốc và giá riêng từ hôm nay, qua mọi rate plan), **chưa tính quy tắc giá**.

### 5. Thuế và phí đơn giản

Thuế và phí dịch vụ là hai phần trăm cấu hình chung (`app.pricing`), mỗi thứ tính trên tổng tiền phòng. Chưa có thuế theo từng thành phố hay từng khách sạn.

## Hệ quả

- Giá chính xác từng đồng và dễ kiểm chứng bằng test với số liệu cụ thể (xem `docs/pricing-examples.md`).
- Thêm loại quy tắc mới chỉ cần thêm một lớp và một nhánh trong `PriceRuleDefinition.toRule()`.
- `priceFromMinor` không phản ánh giảm giá ở lại lâu hay phụ thu: search hiển thị "giá từ" mang tính tham khảo; giá thật luôn là báo giá.
- Giá gốc lúc tạo loại phòng lấy từ sự kiện của property-service; sau đó pricing-service là nguồn thật của giá.

## Phương án đã cân nhắc

1. **Dùng `double` hoặc `BigDecimal` cho tiền.** `double` sai số; `BigDecimal` đúng nhưng dài dòng và dễ quên chỉ định làm tròn. Số nguyên cộng basis points đơn giản và đủ.
2. **Mọi quy tắc cộng dồn.** Đơn giản nhưng host không thể đặt "Tết thay cho hè"; sẽ phải xóa quy tắc cũ mỗi mùa.
3. **Lưu báo giá trong PostgreSQL.** Bền hơn nhưng cần job dọn dẹp và bảng lớn dần; không cần độ bền cho dữ liệu sống 15 phút.
4. **Phát một sự kiện mỗi lần đổi giá.** Đơn giản nhưng một lần host nhập lịch giá cả năm có thể tạo hàng trăm sự kiện.
