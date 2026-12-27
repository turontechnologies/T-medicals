package com.turontechnologies.tmedicals.modules.laboratory.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.laboratory.dto.CancelTestInput;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabCounts;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabTaskResponse;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabTaskRow;
import com.turontechnologies.tmedicals.modules.laboratory.dto.ResultInput;
import com.turontechnologies.tmedicals.modules.laboratory.service.LabFiles;
import com.turontechnologies.tmedicals.modules.laboratory.service.LabTaskService;
import com.turontechnologies.tmedicals.modules.laboratory.service.LabTaskService.View;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contract §8.1–8.8, plus the profile's lab section (§5.9). */
@Tag(name = "Laboratory")
@RestController
@RequestMapping("${app.api.base-path}")
@RequiredArgsConstructor
public class LabTaskController {

    private final LabTaskService tasks;
    private final LabFiles files;

    @GetMapping("/lab/tasks")
    public ApiResponse<PageResponse<LabTaskRow>> list(
            @RequestParam(required = false) String view,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(tasks.list(View.parse(view), q, page, size));
    }

    @GetMapping("/lab/tasks/counts")
    public ApiResponse<LabCounts> counts() {
        return ApiResponse.ok(tasks.counts());
    }

    @GetMapping("/lab/tasks/{id}")
    public ApiResponse<LabTaskResponse> get(@PathVariable String id) {
        return ApiResponse.ok(tasks.get(id));
    }

    @PostMapping("/lab/tasks/{id}/start")
    public ApiResponse<LabTaskResponse> start(@PathVariable String id) {
        return ApiResponse.ok("Processing started.", tasks.start(id));
    }

    @PutMapping("/lab/tasks/{id}/tests/{i}/result")
    public ApiResponse<LabTaskResponse> result(
            @PathVariable String id, @PathVariable int i, @Valid @RequestBody ResultInput in) {
        return ApiResponse.ok("Result saved.", tasks.enterResult(id, i, in));
    }

    @PostMapping("/lab/tasks/{id}/tests/{i}/cancel")
    public ApiResponse<LabTaskResponse> cancelTest(
            @PathVariable String id, @PathVariable int i, @Valid @RequestBody CancelTestInput in) {
        var result = tasks.cancelTest(id, i, in);
        return ApiResponse.ok(result.message(), result.task());
    }

    @PostMapping("/lab/tasks/{id}/complete")
    public ApiResponse<LabTaskResponse> complete(@PathVariable String id) {
        return ApiResponse.ok("Results sent to the doctor.", tasks.complete(id));
    }

    @GetMapping("/patients/{id}/lab-tasks")
    public ApiResponse<PageResponse<LabTaskRow>> forPatient(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(tasks.forPatient(id, page, size));
    }

    /** A result file from a signed link (§8.8). No token: the link itself is the permission. */
    @GetMapping("/lab/files/{id}")
    public ResponseEntity<byte[]> file(
            @PathVariable String id, @RequestParam long expires, @RequestParam String signature) {
        LabFiles.Download f = files.open(id, expires, signature);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(f.name(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(f.data());
    }
}
