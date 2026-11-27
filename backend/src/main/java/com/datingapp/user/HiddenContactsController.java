package com.datingapp.user;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me/hidden-contacts")
@Tag(name = "Privacy")
public class HiddenContactsController {

    private final HiddenContactsService service;

    public HiddenContactsController(HiddenContactsService service) {
        this.service = service;
    }

    public record HiddenContactsRequest(
            @NotNull @Size(max = HiddenContactsService.MAX_CONTACTS)
            List<@NotNull @Size(max = 40) String> phoneNumbers) {
    }

    @GetMapping
    @Operation(summary = "Whether I'm hidden from my contacts")
    public ApiResponse<HiddenContactsService.Status> status(@CurrentUserId UUID userId) {
        return ApiResponse.ok(service.status(userId));
    }

    @PutMapping
    @Operation(summary = "Hide me from these phone numbers (replaces the list). Only keyed hashes are stored.")
    public ApiResponse<HiddenContactsService.Status> replace(@CurrentUserId UUID userId,
                                                            @Valid @RequestBody HiddenContactsRequest body) {
        return ApiResponse.ok(service.replace(userId, body.phoneNumbers()));
    }

    @DeleteMapping
    @Operation(summary = "Stop hiding me from my contacts (deletes the stored hashes)")
    public ApiResponse<HiddenContactsService.Status> clear(@CurrentUserId UUID userId) {
        return ApiResponse.ok(service.clear(userId));
    }
}
