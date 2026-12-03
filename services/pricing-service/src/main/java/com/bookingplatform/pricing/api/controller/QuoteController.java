package com.bookingplatform.pricing.api.controller;

import com.bookingplatform.pricing.api.dto.QuoteRequest;
import com.bookingplatform.pricing.api.dto.QuoteResponse;
import com.bookingplatform.pricing.application.usecase.CreateQuote;
import com.bookingplatform.pricing.application.usecase.GetQuote;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Báo giá. POST: người đã đăng nhập. GET: chỉ SERVICE hoặc ADMIN (xem
 * SecurityConfig).
 */
@RestController
@RequestMapping("/api/v1/pricing/quotes")
public class QuoteController {

    private final CreateQuote createQuote;
    private final GetQuote getQuote;

    public QuoteController(CreateQuote createQuote, GetQuote getQuote) {
        this.createQuote = createQuote;
        this.getQuote = getQuote;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public QuoteResponse create(@Valid @RequestBody QuoteRequest request) {
        return QuoteResponse.from(createQuote.execute(request.toCommand()));
    }

    @GetMapping("/{quoteId}")
    public QuoteResponse get(@PathVariable UUID quoteId) {
        return QuoteResponse.from(getQuote.execute(quoteId));
    }
}
