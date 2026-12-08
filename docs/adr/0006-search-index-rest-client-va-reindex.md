# ADR 0006: Search-service nói chuyện với Elasticsearch bằng REST thuần; idempotent bằng external versioning; reindex bằng ghi kép

- Trạng thái: chấp nhận
- Ngày: 14/12/2026 (tuần 8)

## Bối cảnh

Index khách sạn phải phản ánh dữ liệu thời gian thực từ các sự kiện Kafka, chịu được sự kiện trùng và sai thứ tự,
và đổi được mapping mà không làm gián đoạn tìm kiếm. Search-service cũng không có database quan hệ để ghi "sự kiện đã xử lý".

## Quyết định

### 1. REST thuần bằng `RestClient` của Spring, không dùng thư viện client của Elastic

Bộ khung có sẵn `spring-boot-starter-data-elasticsearch`. Thư viện này kéo theo client Java của Elastic, mà **phiên bản client phải cùng dòng chính với server**
(image trong docker-compose là 9.1.0). Spring Boot 4.1 và Spring Data Elasticsearch có thể chọn phiên bản client lệch với image, gây lỗi chỉ lộ ra lúc chạy.

Ta chỉ cần vài lệnh REST (ghi, xóa, cập nhật bằng script, tìm kiếm, quản lý alias, reindex). Gọi thẳng REST bằng `RestClient`:
- thấy rõ từng lệnh gửi đi, dễ gỡ lỗi bằng `curl`;
- không phụ thuộc phiên bản client, chỉ phụ thuộc giao thức REST ổn định của Elasticsearch;
- bỏ được một dependency nặng.

Đánh đổi: tự viết phần đọc JSON phản hồi và không có Spring Data repository. Với số lệnh ít như vậy thì đáng. Nếu sau này cần truy vấn phức tạp, cân nhắc lại.

### 2. Idempotent bằng external versioning, không cần bảng "đã xử lý"

Ghi tài liệu với `version_type=external`, phiên bản là thời điểm sự kiện tính bằng micro-giây. Elasticsearch chỉ nhận bản có phiên bản **lớn hơn** bản đang có.
Nhờ vậy cùng một cơ chế cho ba việc: bỏ qua sự kiện trùng, bỏ qua sự kiện cũ đến muộn, và không để lệnh sửa cũ làm sống lại khách sạn đã gỡ
(Elasticsearch giữ phiên bản của tài liệu đã xóa 10 phút, `index.gc_deletes`).

### 3. Giá lưu riêng trong `property_signals`

Pricing-service là nguồn giá thật, nhưng `PriceChanged` có thể đến trước sự kiện đăng. Nếu chỉ cập nhật tài liệu thì giá đến trước bị mất.
Giá được lưu độc lập trong index `property_signals` và được gộp vào tài liệu khi đăng hoặc sửa, kèm bước kiểm tra lại sau khi ghi. Index này cũng sẽ giữ điểm đánh giá ở tuần 16.

### 4. Gỡ đăng là xóa tài liệu

Theo yêu cầu "gỡ đăng thì biến mất khỏi index". Tài liệu không có cờ "đã đăng"; có mặt trong index nghĩa là đang đăng.

### 5. Reindex không downtime bằng ghi kép

Hai alias: đọc (`properties`) và ghi (`properties_write`). Khi reindex, alias ghi tạm trỏ vào cả index cũ và mới, nên mọi thay đổi trong lúc chép đều đến được index mới;
sau đó đổi alias đọc nguyên tử. Danh sách index ghi được nhớ vài giây để khỏi hỏi Elasticsearch mỗi lần ghi, và reindex chờ lâu hơn khoảng đó trước khi chép để mọi bản service kịp nhận ra danh sách mới.

Việc tạo index đích bằng tên suy ra từ index hiện tại cũng là "khóa": hai lần reindex đồng thời tính ra cùng tên, lần hai thất bại vì index đã tồn tại.

### 6. Mapping `strict`, analyzer bỏ dấu tiếng Việt

`dynamic: strict` để gõ nhầm tên trường bị từ chối ngay. Analyzer `standard` + `lowercase` + `asciifolding` để tìm "da nang" ra "Đà Nẵng".

## Hệ quả

- Không có thư viện client của Elastic trong dự án, nên không có nguy cơ lệch phiên bản client và server.
- Reindex an toàn nhưng chiếm thêm không gian đĩa và công ghi gấp đôi trong lúc chạy.
- Khi Elasticsearch ngừng lâu, sự kiện thất bại sau bốn lần thử lại và chuyển sang topic `.DLT`; vì xử lý idempotent nên phát lại từ `.DLT` hoặc từ đầu topic đều an toàn.
- Phát lại toàn bộ sự kiện từ đầu topic cũng là cách dựng lại index từ số không.

## Phương án đã cân nhắc

1. **Spring Data Elasticsearch.** Tiện cho truy vấn phức tạp nhưng rủi ro lệch phiên bản và che mất các chi tiết ta cần kiểm soát (external versioning, script cập nhật, alias).
2. **Bảng "đã xử lý" trong PostgreSQL.** Cần thêm database cho search-service chỉ để chống trùng; external versioning làm được cùng việc mà còn xử lý được sai thứ tự.
3. **Cờ `published` thay vì xóa tài liệu.** Giữ được giá và dữ liệu khi gỡ đăng nhưng trái yêu cầu "biến mất khỏi index", và mọi truy vấn phải nhớ lọc cờ.
4. **Reindex rồi chép lại phần thay đổi sau khi đổi alias.** Không xử lý được việc gỡ đăng xảy ra trong lúc chép (tài liệu đã xóa ở index cũ vẫn nằm ở index mới).
