package com.turontechnologies.tmedicals.modules.notifications.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.modules.notifications.dto.NotificationPage;
import com.turontechnologies.tmedicals.modules.notifications.dto.UnreadCount;
import com.turontechnologies.tmedicals.modules.notifications.service.NotificationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contract §14.1–14.4. */
@Tag(name = "Notifications")
@RestController
@RequestMapping("${app.api.base-path}/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notifications;

    @GetMapping
    public ApiResponse<NotificationPage> list(
            @RequestParam(required = false) String show,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(notifications.list(show, type, page, size));
    }

    @GetMapping("/unread-count")
    public ApiResponse<UnreadCount> unread() {
        return ApiResponse.ok(notifications.unread());
    }

    @PostMapping("/{id}/read")
    public ApiResponse<UnreadCount> read(@PathVariable String id) {
        return ApiResponse.ok(notifications.read(id));
    }

    @PostMapping("/read-all")
    public ApiResponse<UnreadCount> readAll() {
        return ApiResponse.ok(notifications.readAll());
    }
}
