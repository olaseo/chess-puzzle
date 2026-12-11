package com.chesspuzzle.web;

import com.chesspuzzle.chess.InvalidPositionException;
import com.chesspuzzle.engine.EngineUnavailableException;
import com.chesspuzzle.games.GameSource;
import com.chesspuzzle.games.GameSourceException;
import com.chesspuzzle.grading.InvalidMoveException;
import com.chesspuzzle.grading.Theme;
import com.chesspuzzle.puzzles.InvalidPuzzleQueryException;
import com.chesspuzzle.puzzles.PracticeKind;
import com.chesspuzzle.puzzles.PuzzleNotFoundException;
import com.chesspuzzle.recognizer.RecognizerUnavailableException;
import com.chesspuzzle.review.ReviewBusyException;
import com.chesspuzzle.review.ReviewNotFoundException;
import com.chesspuzzle.review.ReviewNotReadyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;

import java.util.Arrays;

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

    /** 퍼즐 요청 쿼리: 빠진 값·형식 오류는 어느 값이 문제인지 알려 준다 */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> missingParam(MissingServletRequestParameterException e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("BAD_REQUEST", e.getParameterName() + " 값이 필요합니다"));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> typeMismatch(MethodArgumentTypeMismatchException e) {
        String msg = e.getRequiredType() == Theme.class
                ? "theme은 " + Arrays.toString(Theme.values()) + " 중 하나여야 합니다"
                : e.getRequiredType() == GameSource.class
                ? "platform은 " + Arrays.toString(GameSource.values()) + " 중 하나여야 합니다"
                : e.getRequiredType() == PracticeKind.class
                ? "theme(연습 종류)은 " + Arrays.toString(PracticeKind.values()) + " 중 하나여야 합니다"
                : e.getName() + " 값의 형식이 잘못되었습니다";
        return ResponseEntity.badRequest().body(new ErrorResponse("BAD_REQUEST", msg));
    }

    @ExceptionHandler(InvalidPuzzleQueryException.class)
    public ResponseEntity<ErrorResponse> invalidPuzzleQuery(InvalidPuzzleQueryException e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("BAD_REQUEST", e.getMessage()));
    }

    @ExceptionHandler(PuzzleNotFoundException.class)
    public ResponseEntity<ErrorResponse> puzzleNotFound(PuzzleNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse("PUZZLE_NOT_FOUND", e.getMessage()));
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

    /** 대국 불러오기 실패: 아이디 없음 404, 사이트 연결 실패·요청 제한 503, 사이트 오류 응답 502 */
    @ExceptionHandler(GameSourceException.class)
    public ResponseEntity<ErrorResponse> gameSource(GameSourceException e) {
        return switch (e.kind()) {
            case BAD_REQUEST -> ResponseEntity.badRequest().body(new ErrorResponse("BAD_REQUEST", e.getMessage()));
            case USER_NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse("USER_NOT_FOUND", e.getMessage()));
            case RATE_LIMITED, UNAVAILABLE -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ErrorResponse("GAME_SOURCE_UNAVAILABLE", e.getMessage()));
            case UPSTREAM_ERROR -> ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new ErrorResponse("GAME_SOURCE_ERROR", e.getMessage()));
        };
    }

    @ExceptionHandler(ReviewNotFoundException.class)
    public ResponseEntity<ErrorResponse> reviewNotFound(ReviewNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse("REVIEW_NOT_FOUND", e.getMessage()));
    }

    @ExceptionHandler(ReviewNotReadyException.class)
    public ResponseEntity<ErrorResponse> reviewNotReady(ReviewNotReadyException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse("REVIEW_NOT_READY", e.getMessage()));
    }

    @ExceptionHandler(ReviewBusyException.class)
    public ResponseEntity<ErrorResponse> reviewBusy(ReviewBusyException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new ErrorResponse("REVIEW_BUSY", e.getMessage()));
    }
}
