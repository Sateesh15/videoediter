package com.example.videoediter.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class VideoSegment {
    private int segmentNumber;
    private String fileName;
    private int startTimeSeconds;
    private int durationSeconds;
    private long fileSizeBytes;
    private String downloadUrl;
}
