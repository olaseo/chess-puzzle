package com.chesspuzzle.web;

import com.chesspuzzle.chess.InvalidPositionException;
import com.chesspuzzle.engine.EngineUnavailableException;
import com.chesspuzzle.grading.InvalidMoveException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 에러 응답 형식: {"error": "INVALID_FEN", "message": "..."} */
@RestControllerAdvice
public class ApiExceptionHandler {

    public record ErrorResponse(String error, String message) {
    }

    @ExceptionHandler(InvalidPositionException.class)
    public ResponseEntity<ErrorResponse> invalidFen(InvalidPositionException e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("INVALID_FEN", e.getMessage()));
    }

    @ExceptionHandler(InvalidMoveException.class)
    public ResponseEntity<ErrorResponse> invalidMove(InvalidMoveException e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("ILLEGAL_MOVE", e.getMessage()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ErrorResponse> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("BAD_REQUEST", "요청 형식이 잘못되었습니다"));
    }

    @ExceptionHandler(EngineUnavailableException.class)
    public ResponseEntity<ErrorResponse> engineUnavailable(EngineUnavailableException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorResponse("ENGINE_UNAVAILABLE", e.getMessage()));
    }
}
