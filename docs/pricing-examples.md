# Bảng ví dụ giá của pricing-service

Mọi con số trong tài liệu này được **in ra trực tiếp từ bộ tính giá thật** (`PricingEngine`), không tính tay, nên khớp với code và với các test.
Tiền tệ là đồng (VND), lưu bằng số nguyên. Thuế và phí đều tính trên **tổng tiền phòng**: phí dịch vụ 5%, thuế 10% (cấu hình trong `app.pricing`).

## Cách đọc

| Khái niệm | Ý nghĩa |
|---|---|
| **basis points** | 1 basis point là 0,01%. 2000 là 20%, 5000 là 50%, -1000 là giảm 10% |
| **ưu tiên (priority)** | Số **nhỏ chạy trước**. Các quy tắc áp nối tiếp nhau lên giá hiện tại của từng đêm |
| **nhóm loại trừ** | Các quy tắc **SEASON** loại trừ nhau, các quy tắc **LONG_STAY** loại trừ nhau: mỗi đêm chỉ quy tắc ưu tiên cao nhất trong nhóm được áp. **WEEKEND** thì cộng dồn với mọi quy tắc khác |
| **đêm** | Từ ngày nhận phòng đến TRƯỚC ngày trả phòng. Đêm "cuối tuần" là đêm thứ Sáu và thứ Bảy |
| **làm tròn** | Nửa lên, ở đơn vị nhỏ nhất, sau MỖI bước áp quy tắc |

Công thức: `tổng = tiền phòng + phí dịch vụ (5%) + thuế (10%)`, trong đó `tiền phòng` là tổng giá các đêm.

## Ví dụ 1: Ba đêm giữa tuần, không có quy tắc

Rate plan có giá gốc 1.000.000 đồng một đêm, ở từ thứ Hai 14/12 đến thứ Năm 17/12.

| Đêm | Thứ | Giá gốc | Quy tắc đã áp (theo thứ tự) | Giá cuối |
|---|---|---:|---|---:|
| 2026-12-14 | Thứ Hai | 1.000.000 | (không có) | **1.000.000** |
| 2026-12-15 | Thứ Ba | 1.000.000 | (không có) | **1.000.000** |
| 2026-12-16 | Thứ Tư | 1.000.000 | (không có) | **1.000.000** |

Tiền phòng **3.000.000**, phí dịch vụ 150.000, thuế 300.000, **tổng 3.450.000**.

## Ví dụ 2: Phụ thu cuối tuần +20%

Quy tắc WEEKEND +2000 (ưu tiên 20). Ở từ thứ Năm 17/12 đến Chủ nhật 20/12: các đêm thứ Năm, thứ Sáu, thứ Bảy.

| Đêm | Thứ | Giá gốc | Quy tắc đã áp (theo thứ tự) | Giá cuối |
|---|---|---:|---|---:|
| 2026-12-17 | Thứ Năm | 1.000.000 | (không có) | **1.000.000** |
| 2026-12-18 | Thứ Sáu | 1.000.000 | cuối tuần +20% | **1.200.000** |
| 2026-12-19 | Thứ Bảy | 1.000.000 | cuối tuần +20% | **1.200.000** |

Tiền phòng **3.400.000**, phí dịch vụ 170.000, thuế 340.000, **tổng 3.910.000**.

## Ví dụ 3: Mùa Noel +50% cộng phụ thu cuối tuần +20%

SEASON +5000 từ 24/12 đến 26/12 (ưu tiên 10) và WEEKEND +2000 (ưu tiên 20). Ở từ 24/12 đến 27/12: thứ Năm, thứ Sáu, thứ Bảy. Đêm thứ Sáu 25/12 dính cả hai quy tắc: mùa chạy trước (ưu tiên nhỏ hơn) rồi mới đến cuối tuần.

| Đêm | Thứ | Giá gốc | Quy tắc đã áp (theo thứ tự) | Giá cuối |
|---|---|---:|---|---:|
| 2026-12-24 | Thứ Năm | 1.000.000 | mùa +50% | **1.500.000** |
| 2026-12-25 | Thứ Sáu | 1.000.000 | mùa +50%, cuối tuần +20% | **1.800.000** |
| 2026-12-26 | Thứ Bảy | 1.000.000 | mùa +50%, cuối tuần +20% | **1.800.000** |

Tiền phòng **5.100.000**, phí dịch vụ 255.000, thuế 510.000, **tổng 5.865.000**.

## Ví dụ 4: Ở đủ 7 đêm giảm 10%

LONG_STAY giảm 1000 khi ở từ 7 đêm (ưu tiên 30). Ở từ thứ Hai 14/12 đến thứ Hai 21/12: đủ 7 đêm nên giảm cho cả 7 đêm.

| Đêm | Thứ | Giá gốc | Quy tắc đã áp (theo thứ tự) | Giá cuối |
|---|---|---:|---|---:|
| 2026-12-14 | Thứ Hai | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-15 | Thứ Ba | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-16 | Thứ Tư | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-17 | Thứ Năm | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-18 | Thứ Sáu | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-19 | Thứ Bảy | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-20 | Chủ nhật | 1.000.000 | ở lâu -10% | **900.000** |

Tiền phòng **6.300.000**, phí dịch vụ 315.000, thuế 630.000, **tổng 7.245.000**.

## Ví dụ 5: Hai mùa chồng lấn: mùa ưu tiên cao hơn thắng

Mùa Noel +50% (ưu tiên 10, 24/12 đến 26/12) và mùa hè +20% (ưu tiên 20, cả tháng 12). Ở từ 23/12 đến 27/12. Đêm 23/12 chỉ có mùa hè; các đêm 24 đến 26/12 có cả hai mùa nên chỉ mùa ưu tiên 10 được áp, KHÔNG cộng dồn thành +70%.

| Đêm | Thứ | Giá gốc | Quy tắc đã áp (theo thứ tự) | Giá cuối |
|---|---|---:|---|---:|
| 2026-12-23 | Thứ Tư | 1.000.000 | mùa +20% | **1.200.000** |
| 2026-12-24 | Thứ Năm | 1.000.000 | mùa +50% | **1.500.000** |
| 2026-12-25 | Thứ Sáu | 1.000.000 | mùa +50% | **1.500.000** |
| 2026-12-26 | Thứ Bảy | 1.000.000 | mùa +50% | **1.500.000** |

Tiền phòng **5.700.000**, phí dịch vụ 285.000, thuế 570.000, **tổng 6.555.000**.

## Ví dụ 6: Nhiều mức giảm ở lại lâu chồng lấn

LONG_STAY giảm 5% từ 3 đêm (ưu tiên 20) và giảm 10% từ 7 đêm (ưu tiên 10). Ở 8 đêm khớp cả hai; ưu tiên 10 thắng nên giảm 10%.

| Đêm | Thứ | Giá gốc | Quy tắc đã áp (theo thứ tự) | Giá cuối |
|---|---|---:|---|---:|
| 2026-12-14 | Thứ Hai | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-15 | Thứ Ba | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-16 | Thứ Tư | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-17 | Thứ Năm | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-18 | Thứ Sáu | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-19 | Thứ Bảy | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-20 | Chủ nhật | 1.000.000 | ở lâu -10% | **900.000** |
| 2026-12-21 | Thứ Hai | 1.000.000 | ở lâu -10% | **900.000** |

Tiền phòng **7.200.000**, phí dịch vụ 360.000, thuế 720.000, **tổng 8.280.000**.

## Ví dụ 7: Cả ba loại quy tắc cùng lúc

SEASON +50% 24 đến 26/12 (ưu tiên 10), WEEKEND +20% (ưu tiên 20), LONG_STAY giảm 5% từ 3 đêm (ưu tiên 30). Ở từ thứ Sáu 25/12 đến thứ Hai 28/12: thứ Sáu, thứ Bảy, Chủ nhật. Chủ nhật 27/12 nằm ngoài mùa và không phải cuối tuần nên chỉ được giảm vì ở lâu.

| Đêm | Thứ | Giá gốc | Quy tắc đã áp (theo thứ tự) | Giá cuối |
|---|---|---:|---|---:|
| 2026-12-25 | Thứ Sáu | 1.000.000 | mùa +50%, cuối tuần +20%, ở lâu -5% | **1.710.000** |
| 2026-12-26 | Thứ Bảy | 1.000.000 | mùa +50%, cuối tuần +20%, ở lâu -5% | **1.710.000** |
| 2026-12-27 | Chủ nhật | 1.000.000 | ở lâu -5% | **950.000** |

Tiền phòng **4.370.000**, phí dịch vụ 218.500, thuế 437.000, **tổng 5.025.500**.

## Ví dụ 8: Thứ tự ưu tiên làm thay đổi kết quả (vì làm tròn)

Giá gốc 101 đồng, một đêm thứ Sáu 18/12. Cuối tuần +50% và một mùa -50%. Cùng hai quy tắc, chỉ đổi ưu tiên: nếu cuối tuần chạy trước thì 101 thành 152 (151,5 làm tròn lên) rồi 76; nếu mùa chạy trước thì 101 thành 51 (50,5 làm tròn lên) rồi 77.

| Đêm | Thứ | Giá gốc | Quy tắc đã áp (theo thứ tự) | Giá cuối |
|---|---|---:|---|---:|
| 2026-12-18 | Thứ Sáu | 101 | cuối tuần +50%, mùa -50% | **76** |

Tiền phòng **76**, phí dịch vụ 4, thuế 8, **tổng 88**.

## Ví dụ 8b: Cùng hai quy tắc nhưng mùa chạy trước

Mùa -50% ưu tiên 10, cuối tuần +50% ưu tiên 20.

| Đêm | Thứ | Giá gốc | Quy tắc đã áp (theo thứ tự) | Giá cuối |
|---|---|---:|---|---:|
| 2026-12-18 | Thứ Sáu | 101 | mùa -50%, cuối tuần +50% | **77** |

Tiền phòng **77**, phí dịch vụ 4, thuế 8, **tổng 89**.

## Chính sách hủy

Mỗi rate plan có một chính sách hủy. Báo giá trả về ngày cuối cùng được hủy miễn phí và tỷ lệ hoàn sau hạn. Ví dụ với ngày nhận phòng 20/12/2026:

| Chính sách | Hủy miễn phí đến hết | Hoàn tiền sau hạn |
|---|---|---:|
| NON_REFUNDABLE | không có (không hoàn tiền) | 0% |
| FLEXIBLE | 19/12/2026 (trước nhận phòng 1 ngày) | 0% |
| MODERATE | 15/12/2026 (trước nhận phòng 5 ngày) | 50% |
| STRICT | 06/12/2026 (trước nhận phòng 14 ngày) | 0% |

Booking-service (tuần 12) dùng các con số này để tính tiền hoàn khi khách hủy.
