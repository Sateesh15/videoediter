package com.example.videoediter.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class VideoInfo {
    private double durationSeconds;
    private String format;
    private long fileSize;
    private int width;
    private int height;
    private double frameRate;
    private String videoCodec;
    private String audioCodec;
}
