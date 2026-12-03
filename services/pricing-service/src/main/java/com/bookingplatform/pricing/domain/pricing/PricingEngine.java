package com.bookingplatform.pricing.domain.pricing;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Bộ tính giá: nhận kỳ lưu trú, giá gốc từng đêm và danh sách quy tắc, trả về
 * giá từng đêm.
 *
 * Thuật toán, cho MỖI đêm:
 * 1. Bắt đầu từ giá gốc của đêm đó.
 * 2. Duyệt các quy tắc theo thứ tự ưu tiên (priority nhỏ chạy trước; bằng nhau
 * thì giữ thứ tự đầu vào).
 * 3. Quy tắc nào áp dụng cho đêm này thì áp lên giá HIỆN TẠI. Nếu nó thuộc một
 * nhóm loại trừ mà nhóm đó
 * đã có quy tắc ưu tiên cao hơn áp rồi thì bỏ qua.
 *
 * Lớp này là HÀM THUẦN: cùng đầu vào luôn cho cùng kết quả, không đọc giờ hệ
 * thống, không truy cập database.
 */
public final class PricingEngine {

    public List<NightLine> priceNights(StayContext stay, Function<LocalDate, Long> baseAmountOf,
            List<PriceRule> rules) {
        List<PriceRule> ordered = rules.stream()
                .sorted(Comparator.comparingInt(PriceRule::priority)) // sắp xếp ổn định: bằng nhau thì giữ thứ tự cũ
                .toList();

        List<NightLine> lines = new ArrayList<>();
        for (LocalDate night = stay.checkIn(); night.isBefore(stay.checkOut()); night = night.plusDays(1)) {
            long base = baseAmountOf.apply(night);
            long amount = base;
            Set<String> usedGroups = new HashSet<>();
            List<AppliedRule> applied = new ArrayList<>();

            for (PriceRule rule : ordered) {
                if (!rule.appliesTo(stay, night)) {
                    continue;
                }
                String group = rule.exclusiveGroup();
                if (group != null && usedGroups.contains(group)) {
                    continue; // đã có quy tắc cùng nhóm ưu tiên cao hơn
                }
                amount = rule.apply(amount);
                if (group != null) {
                    usedGroups.add(group);
                }
                applied.add(new AppliedRule(rule.type(), rule.percentBasisPoints()));
            }
            lines.add(new NightLine(night, base, amount, List.copyOf(applied)));
        }
        return lines;
    }
}
