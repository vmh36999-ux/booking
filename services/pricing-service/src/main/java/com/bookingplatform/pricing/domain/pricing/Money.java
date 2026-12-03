package com.bookingplatform.pricing.domain.pricing;

/**
 * Tính tiền chính xác bằng SỐ NGUYÊN.
 *
 * Tiền luôn là số nguyên ở đơn vị nhỏ nhất của tiền tệ (đồng với VND, cent với
 * USD): không dùng số thực (double)
 * vì 0,1 + 0,2 không bằng 0,3 trong máy tính, và sai số nhỏ nhân lên thành hóa
 * đơn sai.
 * Phần trăm tính bằng "basis points": 1 basis point là 0,01%, nên 10000 là
 * 100%, 2000 là 20%, -1000 là giảm 10%.
 * Làm tròn NỬA LÊN tại đơn vị nhỏ nhất.
 */
public class Money {
    public static final int BASIS = 10_000;

    private Money() {
    }

    public static long adjust(long amountMinor, int basisPoints) {
        if (basisPoints <= -BASIS) {
            throw new IllegalArgumentException("Maximum discount is 99.99% (-9999 basis points)");
        }
        return divideRoundHalfUp(Math.multiplyExact(amountMinor, (long) BASIS + basisPoints), BASIS);
    }

    /** Một phần trăm của số tiền (dùng cho thuế và phí). */
    public static long percentOf(long amountMinor, int basisPoints) {
        return divideRoundHalfUp(Math.multiplyExact(amountMinor, (long) basisPoints), BASIS);
    }

    private static long divideRoundHalfUp(long numerator, long divisor) {
        long quotient = numerator / divisor;
        long remainder = numerator % divisor;
        if (Math.abs(remainder) * 2 >= divisor) {
            quotient += numerator >= 0 ? 1 : -1;
        }
        return quotient;
    }
}
