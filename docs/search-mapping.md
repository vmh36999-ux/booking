# Mapping của index khách sạn (search-service)

Tài liệu này mô tả index `properties` trong Elasticsearch: các trường, cách tìm kiếm, cách dữ liệu đi vào, và cách reindex không downtime.
File mapping thật nằm ở `services/search-service/src/main/resources/elasticsearch/properties-index.json` và được dùng cả lúc khởi động lẫn lúc reindex.

## Index và alias

| Tên | Loại | Ý nghĩa |
|---|---|---|
| `properties_v1`, `properties_v2`... | index | Nơi chứa dữ liệu thật. Mỗi lần reindex tạo một index mới với số phiên bản tăng lên |
| `properties` | alias | Dùng để **tìm kiếm**. Luôn trỏ vào **đúng một** index |
| `properties_write` | alias | Dùng để **ghi**. Bình thường trỏ vào cùng index; khi reindex tạm trỏ vào **cả hai** index (ghi kép) |
| `property_signals` | index | Giữ "tín hiệu" của khách sạn (giá do pricing báo, sau này là đánh giá), độc lập với việc khách sạn đã đăng hay chưa |

Mã nguồn không bao giờ ghi thẳng vào `properties_v1`; luôn đi qua alias, nên đổi index không cần sửa code.

## Các trường

| Trường | Kiểu | Phân tích | Dùng để | Nguồn |
|---|---|---|---|---|
| `name` | `text` + `name.keyword` | `vi_text` | Tìm theo tên; `keyword` để sắp xếp, gom nhóm | `PropertySnapshot.name` |
| `description` | `text` | `vi_text` | Tìm theo mô tả | `description` |
| `city` | `text` + `city.keyword` | `vi_text` | Lọc theo thành phố (gõ không dấu cũng khớp) | `city` |
| `country` | `keyword` | không | Lọc chính xác theo mã quốc gia | `country` |
| `address` | `text` | `vi_text` | Tìm theo địa chỉ | `address` |
| `location` | `geo_point` | không | Tìm theo khoảng cách, trong khung bản đồ (tuần 9) | `latitude`, `longitude` |
| `amenities` | `keyword` (mảng) | không | Lọc theo tiện nghi (`WIFI`, `POOL`...) | `amenities` |
| `price_from` | `long` | không | Lọc theo khoảng giá, sắp xếp. Đơn vị nhỏ nhất của tiền tệ (đồng với VND) | `PriceChanged`, nếu chưa có thì `priceFromMinor` |
| `currency` | `keyword` | không | Tiền tệ của `price_from` | `currency` |
| `rating` | `float` | không | Sắp xếp theo đánh giá. **Để trống đến tuần 16** (chưa có đánh giá) | review-service (sau này) |
| `review_count` | `integer` | không | Số đánh giá. Hiện luôn bằng 0 | review-service (sau này) |
| `max_guests` | `integer` | không | Lọc theo số khách | `maxGuests` (lớn nhất các loại phòng) |
| `host_id` | `keyword` | không | Biết khách sạn của host nào | `hostId` |
| `price_version` | `long` | không | Số phiên bản của giá (thời điểm sự kiện `PriceChanged`), để bỏ qua giá cũ đến muộn | tự tính |
| `indexed_at` | `date` | không | Thời điểm ghi vào index (gỡ lỗi) | tự tính |

**`dynamic: strict`:** ghi một trường chưa khai báo (ví dụ gõ nhầm tên) bị Elasticsearch **từ chối** thay vì lặng lẽ tạo trường mới. Muốn thêm trường thì sửa file mapping rồi reindex.

## Phân tích văn bản: tìm không dấu

Analyzer `vi_text` = `standard` + `lowercase` + `asciifolding`. Nhờ `asciifolding`, "Đà Nẵng" được lưu thành hai từ `da` và `nang`, nên khách gõ **"da nang"** hay **"Đà Nẵng"** đều tìm thấy.

## Một tài liệu mẫu

```json
{
  "name": "Sunrise Đà Nẵng Hotel",
  "description": "Khách sạn gần biển",
  "city": "Đà Nẵng",
  "country": "VN",
  "address": "1 Võ Nguyên Giáp",
  "location": { "lat": 16.0544, "lon": 108.2022 },
  "amenities": ["WIFI", "POOL", "BREAKFAST"],
  "price_from": 900000,
  "currency": "VND",
  "price_version": 1797218531123456,
  "review_count": 0,
  "max_guests": 4,
  "host_id": "a1b2c3d4-0000-4000-8000-000000000001",
  "indexed_at": "2026-12-14T03:00:00Z"
}
```

`_id` của tài liệu chính là `propertyId`. Một khách sạn đã đăng có đúng một tài liệu; gỡ đăng thì tài liệu bị **xóa** khỏi index.

## Dữ liệu đi vào như thế nào

| Sự kiện (topic) | Việc làm |
|---|---|
| `PropertyPublished` (`property.events`) | Ghi tài liệu (thêm mới) |
| `PropertyUpdated` (`property.events`) | Ghi đè tài liệu |
| `PropertyUnpublished` (`property.events`) | Xóa tài liệu |
| `PriceChanged` (`pricing.events`) | Lưu giá vào `property_signals`, rồi cập nhật `price_from` nếu khách sạn đã có trong index |
| Các sự kiện khác (`RoomTypeCreated`...) | Bỏ qua |

### Idempotent và chịu được sai thứ tự, không cần bảng "đã xử lý"

Mỗi lần ghi dùng **external versioning** của Elasticsearch: `PUT /{index}/_doc/{id}?version=N&version_type=external`, trong đó `N` là thời điểm của sự kiện tính bằng micro-giây.
Elasticsearch chỉ nhận nếu `N` **lớn hơn** phiên bản đang có (lỗi 409 nghĩa là sự kiện cũ hơn hoặc trùng và được bỏ qua):

| Tình huống | Kết quả |
|---|---|
| Cùng một sự kiện đến hai lần | Lần hai bị từ chối (409), không đổi gì |
| Sự kiện cũ đến sau sự kiện mới | Bị từ chối, không ghi đè dữ liệu mới |
| `PropertyUpdated` cũ đến sau `PropertyUnpublished` | Không làm khách sạn đã gỡ xuất hiện lại (Elasticsearch nhớ phiên bản của tài liệu đã xóa trong 10 phút, cấu hình `index.gc_deletes`) |
| `PropertyUnpublished` cũ đến sau khi đã đăng lại | Không xóa nhầm lần đăng mới |

Giới hạn đã biết: sự kiện đến muộn hơn 10 phút sau khi tài liệu bị xóa thì Elasticsearch không còn nhớ phiên bản đã xóa. Với Kafka theo thứ tự trong cùng khóa thì điều này gần như không xảy ra.

### Giá: pricing-service mới là nguồn thật

Giá trong ảnh chụp của property-service chỉ là giá gốc lúc tạo loại phòng. Giá thật do pricing-service giữ và báo bằng `PriceChanged`.
Vì giá có thể đến **trước**, **sau** hoặc **đúng lúc** với sự kiện đăng, giá được lưu riêng trong `property_signals`; khi đăng hoặc sửa khách sạn, nếu đã có giá của pricing thì dùng giá đó, và kiểm tra lại một lần sau khi ghi.
Thứ tự nào cũng cho cùng kết quả.

## Reindex không downtime

Cần reindex khi đổi mapping (thêm trường, đổi analyzer). Gọi `POST /api/v1/admin/search/reindex` (vai trò ADMIN, cổng 8085):

1. Tạo `properties_v(N+1)` theo mapping hiện tại. Nếu index này đã tồn tại thì đang có lần reindex khác (trả 409).
2. Gắn `properties_write` vào cả index cũ và mới: từ giờ mọi thay đổi được **ghi vào cả hai**.
3. Chép dữ liệu từ index cũ sang mới (`_reindex`, external versioning nên không ghi đè bản mới hơn).
4. Đổi alias `properties` từ index cũ sang mới trong **một thao tác nguyên tử**.
5. Gỡ index cũ khỏi `properties_write`, rồi xóa index cũ.

Truy vấn luôn đi qua alias `properties` nên không bao giờ thấy index trống hay dở dang. Ghi kép ở bước 2 đảm bảo không mất thay đổi nào xảy ra trong lúc chép (kể cả việc gỡ đăng).
