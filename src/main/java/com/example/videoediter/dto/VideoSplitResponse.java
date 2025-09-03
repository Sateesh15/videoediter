package com.example.videoediter.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class VideoSplitResponse {
    private String status;
    private String message;
    private String videoId;
    private String originalFileName;
    private int totalDurationSeconds;
    private int segmentDurationSeconds;
    private int numberOfSegments;
    private List<VideoSegment> segments;

    public VideoSplitResponse(String status, String message, List<VideoSegment> segments) {
        this.status = status;
        this.message = message;
        this.segments = segments;
    }
}
