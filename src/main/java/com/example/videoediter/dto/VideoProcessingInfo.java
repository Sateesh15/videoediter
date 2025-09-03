package com.example.videoediter.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class VideoProcessingInfo {
    private String videoId;
    private String status;
    private int totalSegments;
    private int processedSegments;
    private String message;
}
