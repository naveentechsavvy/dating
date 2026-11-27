package com.datingapp.media;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.security.CurrentUserId;
import com.datingapp.media.PhotoService.PhotoView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Photos")
public class PhotoController {

    private final PhotoService photoService;

    public PhotoController(PhotoService photoService) {
        this.photoService = photoService;
    }

    public record ReorderPhotosRequest(@NotNull @Size(max = Photo.MAX_PER_USER) List<@NotNull UUID> photoIds) {
    }

    @GetMapping("/api/v1/me/photos")
    @Operation(summary = "List my photos in display order")
    public ApiResponse<List<PhotoView>> list(@CurrentUserId UUID userId) {
        return ApiResponse.ok(photoService.listPhotos(userId));
    }

    @PostMapping(path = "/api/v1/me/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload a photo (JPEG or PNG, up to 10 MB, at most 6 photos)")
    public ApiResponse<List<PhotoView>> upload(@CurrentUserId UUID userId,
                                               @RequestPart("file") MultipartFile file) {
        if (file.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_IMAGE);
        }
        try {
            return ApiResponse.ok(photoService.upload(userId, file.getBytes()));
        } catch (IOException e) {
            throw new ApiException(ErrorCode.MALFORMED_REQUEST);
        }
    }

    @DeleteMapping("/api/v1/me/photos/{photoId}")
    @Operation(summary = "Delete one of my photos")
    public ApiResponse<List<PhotoView>> delete(@CurrentUserId UUID userId, @PathVariable UUID photoId) {
        return ApiResponse.ok(photoService.delete(userId, photoId));
    }

    @PutMapping("/api/v1/me/photos/order")
    @Operation(summary = "Reorder my photos. The first one becomes the main photo.")
    public ApiResponse<List<PhotoView>> reorder(@CurrentUserId UUID userId,
                                                @Valid @RequestBody ReorderPhotosRequest body) {
        return ApiResponse.ok(photoService.reorder(userId, body.photoIds()));
    }

    public record PhotoPrivacyRequest(@NotNull PhotoService.PhotoPrivacy privacy) {
    }

    @PutMapping("/api/v1/me/photos/{photoId}/privacy")
    @Operation(summary = "Show a photo to everyone, or only to my matches")
    public ApiResponse<List<PhotoView>> setPrivacy(@CurrentUserId UUID userId, @PathVariable UUID photoId,
                                                  @Valid @RequestBody PhotoPrivacyRequest body) {
        return ApiResponse.ok(photoService.setPrivacy(userId, photoId, body.privacy()));
    }

    @GetMapping("/api/v1/photos/{photoId}")
    @Operation(summary = "Get photo image bytes (requires access to the photo)")
    public ResponseEntity<byte[]> content(@CurrentUserId UUID userId, @PathVariable UUID photoId) {
        PhotoService.PhotoContent content = photoService.getContent(userId, photoId);
        // Photo bytes never change for a given id, so clients may cache them privately.
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .body(content.bytes());
    }
}
