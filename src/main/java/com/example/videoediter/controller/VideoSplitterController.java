package com.example.videoediter.controller;

import com.example.videoediter.dto.VideoInfo;
import com.example.videoediter.dto.VideoProcessingInfo;
import com.example.videoediter.dto.VideoSplitResponse;
import com.example.videoediter.service.VideoProcessingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/video")
@CrossOrigin(origins = "*")
public class VideoSplitterController {

    @Autowired
    private VideoProcessingService videoProcessingService;

    // Maximum file size in bytes (5GB)
    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024 * 1024;

    @PostMapping("/split")
    public ResponseEntity<?> splitVideo(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "segmentDuration", defaultValue = "30") int segmentDuration) {

        try {
            // Validate file size BEFORE processing
            if (file.getSize() > MAX_FILE_SIZE) {
                return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                        .body(Map.of(
                                "status", "error",
                                "message", "File size exceeds 5GB limit",
                                "fileSize", formatFileSize(file.getSize()),
                                "maxSize", "5GB"
                        ));
            }

            // Validate file is not empty
            if (file.isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("status", "error", "message", "File is empty"));
            }

            // Check if file is video
            if (!isVideoFile(file)) {
                return ResponseEntity.badRequest()
                        .body(new VideoSplitResponse("Error", "File must be a video", null));
            }

            // Process video
            VideoSplitResponse response = videoProcessingService.splitVideo(file, segmentDuration);
            return ResponseEntity.ok(response);

        } catch (MaxUploadSizeExceededException e) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                    .body(Map.of(
                            "status", "error",
                            "message", "File size exceeds maximum upload limit",
                            "errorCode", "FILE_TOO_LARGE"
                    ));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(new VideoSplitResponse("Error", e.getMessage(), null));
        }
    }

    @GetMapping("/download/{fileName}")
    public ResponseEntity<Resource> downloadVideoSegment(@PathVariable String fileName) {
        try {
            Resource resource = videoProcessingService.loadVideoSegment(fileName);

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + fileName + "\"")
                    .body(resource);

        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/info/{videoId}")
    public ResponseEntity<VideoProcessingInfo> getVideoInfo(@PathVariable String videoId) {
        try {
            VideoInfo info = videoProcessingService.getVideoInfo(videoId);
            VideoProcessingInfo processingInfo = new VideoProcessingInfo();

            // Map VideoInfo to VideoProcessingInfo
            processingInfo.setVideoId(videoId);
            processingInfo.setStatus("Success");
            processingInfo.setTotalSegments(1); // Set actual value if available
            processingInfo.setProcessedSegments(1); // Set actual value if available
            processingInfo.setMessage(String.format("Video info retrieved - Duration: %.2fs, Size: %dx%d",
                    info.getDurationSeconds(), info.getWidth(), info.getHeight()));

            return ResponseEntity.ok(processingInfo);
        } catch (Exception e) {
            VideoProcessingInfo errorInfo = new VideoProcessingInfo();
            errorInfo.setVideoId(videoId);
            errorInfo.setStatus("Error");
            errorInfo.setMessage("Error retrieving video info: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorInfo);
        }
    }

    private boolean isVideoFile(MultipartFile file) {
        String contentType = file.getContentType();
        return contentType != null && contentType.startsWith("video/");
    }

    private String formatFileSize(long bytes) {
        if (bytes >= 1024 * 1024 * 1024) {
            return String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        } else if (bytes >= 1024 * 1024) {
            return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
        } else {
            return String.format("%.2f KB", bytes / 1024.0);
        }
    }

    // Global exception handler for this controller
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> handleMaxSizeException(MaxUploadSizeExceededException exc) {
        Map<String, String> response = new HashMap<>();
        response.put("status", "error");
        response.put("message", "File size exceeds maximum allowed limit of 5GB!");
        response.put("maxSize", "5GB");
        response.put("errorCode", "FILE_TOO_LARGE");

        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(response);
    }
}