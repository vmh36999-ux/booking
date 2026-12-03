package com.bookingplatform.pricing.application.usecase;

import com.bookingplatform.pricing.domain.exception.QuoteNotFoundException;
import com.bookingplatform.pricing.domain.model.Quote;
import com.bookingplatform.pricing.domain.port.QuoteStore;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Lấy lại một báo giá đã chốt (booking-service dùng). Hết hạn hoặc không có thì
 * như nhau: không tìm thấy.
 */
@Service
public class GetQuote {

    private final QuoteStore store;

    public GetQuote(QuoteStore store) {
        this.store = store;
    }

    public Quote execute(UUID quoteId) {
        return store.find(quoteId).orElseThrow(QuoteNotFoundException::new);
    }
}
