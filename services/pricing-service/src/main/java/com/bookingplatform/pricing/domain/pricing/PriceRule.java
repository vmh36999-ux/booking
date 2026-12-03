package com.bookingplatform.pricing.domain.pricing;

import java.time.LocalDate;

/**
 * Một quy tắc giá. Mỗi loại quy tắc là một lớp riêng cài đặt interface này.
 *
 * priority: số NHỎ chạy TRƯỚC. Các quy tắc áp nối tiếp nhau trên giá của từng
 * đêm,
 * nên thứ tự quyết định kết quả (vì mỗi bước làm tròn).
 *
 * exclusiveGroup: quy tắc cùng nhóm LOẠI TRỪ nhau. Với mỗi đêm, chỉ quy tắc ưu
 * tiên cao nhất (priority nhỏ nhất)
 * trong nhóm được áp; các quy tắc khác cùng nhóm bị bỏ qua. null nghĩa là cộng
 * dồn với mọi quy tắc khác.
 */
public interface PriceRule {

    RuleType type();

    int priority();

    /** Mức điều chỉnh có dấu, để hiển thị: +2000 là tăng 20%, -1000 là giảm 10%. */
    int percentBasisPoints();

    default String exclusiveGroup() {
        return null;
    }

    boolean appliesTo(StayContext stay, LocalDate night);

    /** Giá mới của đêm sau khi áp quy tắc này lên giá hiện tại. */
    long apply(long currentAmountMinor);
}
