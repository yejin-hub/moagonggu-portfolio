package com.moagonggu.backend.groupbuy;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.access.AccessDeniedException;
import com.moagonggu.backend.order.StockUnavailableException;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ProblemDetail conflict(org.springframework.dao.DataIntegrityViolationException exception){
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,"요청이 이미 처리되었거나 현재 상태와 충돌합니다. 최신 내역을 확인해 주세요.");
    }
    @ExceptionHandler({MethodArgumentNotValidException.class,MethodArgumentTypeMismatchException.class,HttpMessageNotReadableException.class})
    public ProblemDetail invalid(Exception exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,"Invalid request fields or values");
    }
    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail status(ResponseStatusException exception) {
        return ProblemDetail.forStatusAndDetail(exception.getStatusCode(),exception.getReason());
    }
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail forbidden(AccessDeniedException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,"Member account is unavailable or access is denied");
    }
    @ExceptionHandler(StockUnavailableException.class)
    public ProblemDetail stockUnavailable(StockUnavailableException exception) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(exception.getStatusCode(), exception.getReason());
        detail.setProperty("productId", exception.getProductId());
        detail.setProperty("availableQuantity", exception.getAvailableQuantity());
        return detail;
    }
}
