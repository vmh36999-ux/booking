package com.bookingplatform.pricing.domain.pricing;

/**
 * Tổng tiền của báo giá. Phí dịch vụ và thuế đều tính trên TỔNG TIỀN PHÒNG
 * (subtotal), mỗi thứ một phần trăm riêng.
 * tổng = tiền phòng + phí dịch vụ + thuế
 */
public record QuoteTotals(long subtotalMinor, long serviceFeeMinor, long taxMinor, long totalMinor) {

    public static QuoteTotals of(long subtotalMinor, int serviceFeeBasisPoints, int taxBasisPoints) {
        long fee = Money.percentOf(subtotalMinor, serviceFeeBasisPoints);
        long tax = Money.percentOf(subtotalMinor, taxBasisPoints);
        return new QuoteTotals(subtotalMinor, fee, tax, subtotalMinor + fee + tax);
    }
}
