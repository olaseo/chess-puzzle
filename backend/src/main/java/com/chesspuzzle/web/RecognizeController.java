package com.chesspuzzle.web;

import com.chesspuzzle.recognizer.RecognizerClient;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/** POST /api/recognize — 인식 서버 중계 (같은 출처 유지). 요청·응답 형식은 인식 서버와 같음 (docs/API.md). */
@RestController
@RequestMapping("/api")
public class RecognizeController {
    static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;   // 인식 서버와 같은 제한

    private final RecognizerClient recognizer;

    public RecognizeController(RecognizerClient recognizer) {
        this.recognizer = recognizer;
    }

    @PostMapping(value = "/recognize", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> recognize(@RequestParam(value = "image", required = false) MultipartFile image,
                                       @RequestParam(value = "orientation", required = false) String orientation)
            throws IOException {
        if (image == null || image.isEmpty()) {
            return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "요청 형식 오류 (multipart 필드 image 필요)");
        }
        if (image.getSize() > MAX_IMAGE_BYTES) {
            return error(HttpStatus.PAYLOAD_TOO_LARGE, "IMAGE_TOO_LARGE", "이미지는 10MB까지입니다");
        }
        return recognizer.recognize(image.getBytes(), image.getOriginalFilename(), image.getContentType(), orientation);
    }

    static ResponseEntity<ApiExceptionHandler.ErrorResponse> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ApiExceptionHandler.ErrorResponse(code, message));
    }
}
