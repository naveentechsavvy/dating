package com.datingapp.chat;

import com.datingapp.chat.ChatService.Icebreaker;
import com.datingapp.chat.ChatService.MessageView;
import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.security.CurrentUserId;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    /**
     * {@code type} is TEXT (with {@code body}) or ICEBREAKER (with {@code icebreakerId}). {@code confirmed}:
     * the sender saw the "this may be hurtful" warning and wants to send it anyway.
     */
    public record SendMessageRequest(@NotNull UUID clientMessageId, @NotNull MessageType type,
                                     @Size(max = ChatService.MAX_TEXT) String body, UUID icebreakerId,
                                     Boolean confirmed) {
    }

    public enum MessageType { TEXT, ICEBREAKER }

    @GetMapping("/matches/{matchId}/messages")
    @Operation(summary = "Messages in a conversation, newest first. Pass `before` (a createdAt) for older pages.")
    public ApiResponse<List<MessageView>> history(@CurrentUserId UUID userId, @PathVariable UUID matchId,
                                                  @RequestParam(required = false) Instant before,
                                                  @RequestParam(defaultValue = "30") int limit) {
        return ApiResponse.ok(chatService.history(userId, matchId, before, limit));
    }

    @PostMapping("/matches/{matchId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Send a text or icebreaker message. Retrying with the same clientMessageId is safe.")
    public ApiResponse<MessageView> send(@CurrentUserId UUID userId, @PathVariable UUID matchId,
                                         @Valid @RequestBody SendMessageRequest body) {
        MessageView sent = body.type() == MessageType.ICEBREAKER
                ? chatService.sendIcebreaker(userId, matchId, body.clientMessageId(), requireIcebreaker(body))
                : chatService.sendText(userId, matchId, body.clientMessageId(), body.body(),
                        Boolean.TRUE.equals(body.confirmed()));
        return ApiResponse.ok(sent);
    }

    @PostMapping(path = "/matches/{matchId}/messages/voice", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Send a voice message (M4A/AAC or Ogg, up to 2 minutes and 2 MB)")
    public ApiResponse<MessageView> sendVoice(@CurrentUserId UUID userId, @PathVariable UUID matchId,
                                              @RequestPart("file") MultipartFile file,
                                              @RequestParam UUID clientMessageId,
                                              @RequestParam int durationMs) {
        try {
            return ApiResponse.ok(chatService.sendVoice(userId, matchId, clientMessageId, file.getBytes(),
                    durationMs));
        } catch (IOException e) {
            throw new ApiException(ErrorCode.MALFORMED_REQUEST);
        }
    }

    @PostMapping(path = "/matches/{matchId}/messages/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Send a photo (JPEG or PNG). Its metadata, including location, is removed.")
    public ApiResponse<MessageView> sendImage(@CurrentUserId UUID userId, @PathVariable UUID matchId,
                                              @RequestPart("file") MultipartFile file,
                                              @RequestParam UUID clientMessageId) {
        try {
            return ApiResponse.ok(chatService.sendImage(userId, matchId, clientMessageId, file.getBytes()));
        } catch (IOException e) {
            throw new ApiException(ErrorCode.MALFORMED_REQUEST);
        }
    }

    @PostMapping("/matches/{matchId}/read")
    @Operation(summary = "Mark the other person's messages as read")
    public ApiResponse<Void> markRead(@CurrentUserId UUID userId, @PathVariable UUID matchId) {
        chatService.markRead(userId, matchId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/matches/{matchId}/typing")
    @Operation(summary = "Tell the other person you're typing (shown for a few seconds; nothing is stored)")
    public ApiResponse<Void> typing(@CurrentUserId UUID userId, @PathVariable UUID matchId) {
        chatService.typing(userId, matchId);
        return ApiResponse.ok(null);
    }

    public record ReactionRequest(@NotNull String emoji) {
    }

    @PutMapping("/messages/{messageId}/reaction")
    @Operation(summary = "React to the other person's message with one of ❤️ 😂 😮 😢 👍 🔥 (replaces your earlier reaction)")
    public ApiResponse<MessageView> react(@CurrentUserId UUID userId, @PathVariable UUID messageId,
                                          @Valid @RequestBody ReactionRequest body) {
        return ApiResponse.ok(chatService.react(userId, messageId, body.emoji()));
    }

    @DeleteMapping("/messages/{messageId}/reaction")
    @Operation(summary = "Remove your reaction from a message")
    public ApiResponse<MessageView> removeReaction(@CurrentUserId UUID userId, @PathVariable UUID messageId) {
        return ApiResponse.ok(chatService.removeReaction(userId, messageId));
    }

    @GetMapping("/messages/{messageId}/audio")
    @Operation(summary = "Voice message audio (participants only)")
    public ResponseEntity<byte[]> audio(@CurrentUserId UUID userId, @PathVariable UUID messageId) {
        byte[] bytes = chatService.audio(userId, messageId);
        boolean ogg = bytes.length > 3 && bytes[0] == 'O' && bytes[1] == 'g';
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(ogg ? "audio/ogg" : "audio/mp4"))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .body(bytes);
    }

    @GetMapping("/messages/{messageId}/image")
    @Operation(summary = "A photo sent in chat (participants only)")
    public ResponseEntity<byte[]> image(@CurrentUserId UUID userId, @PathVariable UUID messageId) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .body(chatService.image(userId, messageId));
    }

    @GetMapping("/icebreakers")
    @Operation(summary = "Three suggested conversation starters")
    public ApiResponse<List<Icebreaker>> icebreakers() {
        return ApiResponse.ok(chatService.icebreakers());
    }

    private static UUID requireIcebreaker(SendMessageRequest body) {
        if (body.icebreakerId() == null) {
            throw new ApiException(ErrorCode.INVALID_ICEBREAKER);
        }
        return body.icebreakerId();
    }
}
