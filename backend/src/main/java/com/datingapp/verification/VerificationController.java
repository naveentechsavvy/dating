package com.datingapp.verification;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.security.CurrentUserId;
import com.datingapp.verification.VerificationService.VerificationStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me/verification")
@Tag(name = "Verification")
public class VerificationController {

    private final VerificationService verification;

    public VerificationController(VerificationService verification) {
        this.verification = verification;
    }

    @GetMapping
    @Operation(summary = "My verification status")
    public ApiResponse<VerificationStatus> status(@CurrentUserId UUID userId) {
        return ApiResponse.ok(verification.status(userId));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Send a selfie for manual review by a moderator (not automated liveness detection)")
    public ApiResponse<VerificationStatus> submit(@CurrentUserId UUID userId,
                                                  @RequestPart("selfie") MultipartFile selfie) {
        try {
            return ApiResponse.ok(verification.submit(userId, selfie.getBytes()));
        } catch (IOException e) {
            throw new ApiException(ErrorCode.MALFORMED_REQUEST);
        }
    }
}
