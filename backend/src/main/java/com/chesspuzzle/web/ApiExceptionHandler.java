package com.chesspuzzle.web;

import com.chesspuzzle.chess.InvalidPositionException;
import com.chesspuzzle.engine.EngineUnavailableException;
import com.chesspuzzle.grading.InvalidMoveException;
import com.chesspuzzle.recognizer.RecognizerUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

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

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            HttpMediaTypeNotSupportedException.class, MultipartException.class})
    public ResponseEntity<ErrorResponse> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("BAD_REQUEST", "요청 형식이 잘못되었습니다"));
    }

    @ExceptionHandler(EngineUnavailableException.class)
    public ResponseEntity<ErrorResponse> engineUnavailable(EngineUnavailableException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorResponse("ENGINE_UNAVAILABLE", e.getMessage()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> tooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(new ErrorResponse("IMAGE_TOO_LARGE", "이미지는 10MB까지입니다"));
    }

    /** 인식 서버 꺼짐·시간 초과 → 503, 인식 서버 5xx → 502 */
    @ExceptionHandler(RecognizerUnavailableException.class)
    public ResponseEntity<ErrorResponse> recognizerUnavailable(RecognizerUnavailableException e) {
        return e.isUpstreamError()
                ? ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ErrorResponse("RECOGNIZER_ERROR", e.getMessage()))
                : ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorResponse("RECOGNIZER_UNAVAILABLE", e.getMessage()));
    }
}
