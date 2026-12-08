package com.bookingplatform.search.api.exception;

import com.bookingplatform.common.web.ProblemFactory;
import com.bookingplatform.search.domain.exception.IndexUnavailableException;
import com.bookingplatform.search.domain.exception.PropertyNotIndexedException;
import com.bookingplatform.search.domain.exception.ReindexInProgressException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class SearchExceptionHandler {

    @ExceptionHandler(PropertyNotIndexedException.class)
    public ProblemDetail notIndexed(PropertyNotIndexedException ex) {
        return ProblemFactory.of(HttpStatus.NOT_FOUND, "PROPERTY_NOT_INDEXED", "Not in index", ex.getMessage());
    }

    @ExceptionHandler(ReindexInProgressException.class)
    public ProblemDetail reindexInProgress(ReindexInProgressException ex) {
        return ProblemFactory.of(HttpStatus.CONFLICT, "REINDEX_IN_PROGRESS", "Reindex in progress", ex.getMessage());
    }

    @ExceptionHandler(IndexUnavailableException.class)
    public ProblemDetail unavailable(IndexUnavailableException ex) {
        return ProblemFactory.of(HttpStatus.SERVICE_UNAVAILABLE, "SEARCH_BACKEND_UNAVAILABLE",
                "Elasticsearch unavailable", ex.getMessage());
    }
}