package com.example.videoediter.service;

import com.example.videoediter.dto.VideoInfo;
import com.example.videoediter.dto.VideoSegment;
import com.example.videoediter.dto.VideoSplitResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class VideoProcessingService {

    @Value("${app.upload.dir:uploads}")
    private String uploadDir;

    @Value("${app.output.dir:output}")
    private String outputDir;

    @Value("${app.ffmpeg.path}")
    private String ffmpegPath;

    @Value("${app.ffprobe.path}")
    private String ffprobePath;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @PostConstruct
    public void init() {
        // Create directories if they don't exist
        createDirectoryIfNotExists(uploadDir);
        createDirectoryIfNotExists(outputDir);

        // Verify FFmpeg is accessible
        if (!isFFmpegAvailable()) {
            log.error("FFmpeg not found at: {}", ffmpegPath);
            log.error("FFprobe not found at: {}", ffprobePath);
            throw new RuntimeException("FFmpeg not found! Please check your configuration.");
        }

        log.info("FFmpeg initialized successfully");
        log.info("Upload directory: {}", uploadDir);
        log.info("Output directory: {}", outputDir);
    }

    private boolean isFFmpegAvailable() {
        return isExecutableAvailable(ffmpegPath) && isExecutableAvailable(ffprobePath);
    }

    private boolean isExecutableAvailable(String executablePath) {
        try {
            ProcessBuilder pb = new ProcessBuilder(executablePath, "-version");
            Process process = pb.start();
            int exitCode = process.waitFor();
            return exitCode == 0;
        } catch (Exception e) {
            log.error("Error checking executable: {}", executablePath, e);
            return false;
        }
    }

    public VideoSplitResponse splitVideo(MultipartFile file, int segmentDuration) throws Exception {
        String videoId = UUID.randomUUID().toString();
        String originalFileName = file.getOriginalFilename();
        String fileExtension = getFileExtension(originalFileName);

        // Save uploaded file
        String uploadedFilePath = saveUploadedFile(file, videoId + fileExtension);

        // Get video information
        VideoInfo videoInfo = getVideoInformation(uploadedFilePath);

        // Calculate segments
        int totalDurationSeconds = (int) videoInfo.getDurationSeconds();
        int numberOfSegments = (int) Math.ceil((double) totalDurationSeconds / segmentDuration);

        log.info("Video Duration: {} seconds, Segments: {}", totalDurationSeconds, numberOfSegments);

        // Split video using FFmpeg
        List<VideoSegment> segments = splitVideoIntoSegments(
                uploadedFilePath, videoId, segmentDuration, numberOfSegments);

        // Create response
        VideoSplitResponse response = new VideoSplitResponse();
        response.setStatus("Success");
        response.setMessage("Video split successfully");
        response.setVideoId(videoId);
        response.setOriginalFileName(originalFileName);
        response.setTotalDurationSeconds(totalDurationSeconds);
        response.setSegmentDurationSeconds(segmentDuration);
        response.setNumberOfSegments(numberOfSegments);
        response.setSegments(segments);

        return response;
    }

    private List<VideoSegment> splitVideoIntoSegments(String inputPath, String videoId,
                                                      int segmentDuration, int numberOfSegments) throws Exception {
        List<VideoSegment> segments = new ArrayList<>();

        for (int i = 0; i < numberOfSegments; i++) {
            int startTime = i * segmentDuration;
            String outputFileName = String.format("%s_segment_%03d.mp4", videoId, i + 1);
            String outputPath = Paths.get(outputDir, outputFileName).toString();

            // Build FFmpeg command
            List<String> command = Arrays.asList(
                    ffmpegPath, // Use configured path
                    "-i", inputPath,
                    "-ss", String.valueOf(startTime), // Start time
                    "-t", String.valueOf(segmentDuration), // Duration
                    "-c", "copy", // Copy without re-encoding (faster)
                    "-avoid_negative_ts", "make_zero", // Handle timestamp issues
                    "-y", // Overwrite output file
                    outputPath
            );

            log.info("Running FFmpeg command: {}", String.join(" ", command));

            // Execute FFmpeg command
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(true);
            Process process = processBuilder.start();

            // Read process output
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    log.debug("FFmpeg output: {}", line);
                    output.append(line).append("\n");
                }
            }

            int exitCode = process.waitFor();
            if (exitCode != 0) {
                log.error("FFmpeg failed with exit code: {}", exitCode);
                log.error("FFmpeg output: {}", output.toString());
                throw new RuntimeException("FFmpeg process failed with exit code: " + exitCode);
            }

            // Create segment info
            File segmentFile = new File(outputPath);
            VideoSegment segment = new VideoSegment();
            segment.setSegmentNumber(i + 1);
            segment.setFileName(outputFileName);
            segment.setStartTimeSeconds(startTime);
            segment.setDurationSeconds(Math.min(segmentDuration,
                    (int) (getTotalDuration(inputPath) - startTime)));
            segment.setFileSizeBytes(segmentFile.length());
            segment.setDownloadUrl("/api/video/download/" + outputFileName);

            segments.add(segment);
        }

        return segments;
    }

    public VideoInfo getVideoInformation(String filePath) throws Exception {
        List<String> command = Arrays.asList(
                ffprobePath, // Use configured path instead of hardcoded "ffprobe"
                "-v", "quiet",
                "-print_format", "json",
                "-show_format",
                "-show_streams",
                filePath
        );

        log.info("Running FFprobe command: {}", String.join(" ", command));

        ProcessBuilder processBuilder = new ProcessBuilder(command);
        Process process = processBuilder.start();

        StringBuilder output = new StringBuilder();
        StringBuilder errorOutput = new StringBuilder();

        // Read standard output
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line);
            }
        }

        // Read error output
        try (BufferedReader errorReader = new BufferedReader(
                new InputStreamReader(process.getErrorStream()))) {
            String line;
            while ((line = errorReader.readLine()) != null) {
                errorOutput.append(line).append("\n");
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            log.error("FFprobe failed with exit code: {}", exitCode);
            log.error("FFprobe error output: {}", errorOutput.toString());
            throw new RuntimeException("FFprobe failed: " + errorOutput.toString());
        }

        // Parse JSON output
        return parseVideoInfo(output.toString());
    }

    private String saveUploadedFile(MultipartFile file, String fileName) throws IOException {
        String filePath = Paths.get(uploadDir, fileName).toString();
        file.transferTo(new File(filePath));
        log.info("File saved to: {}", filePath);
        return filePath;
    }

    private void createDirectoryIfNotExists(String dirPath) {
        File directory = new File(dirPath);
        if (!directory.exists()) {
            boolean created = directory.mkdirs();
            if (created) {
                log.info("Created directory: {}", dirPath);
            } else {
                log.error("Failed to create directory: {}", dirPath);
            }
        }
    }

    private String getFileExtension(String fileName) {
        if (fileName == null || fileName.lastIndexOf('.') == -1) {
            return ".mp4"; // Default extension
        }
        return fileName.substring(fileName.lastIndexOf('.'));
    }

    public Resource loadVideoSegment(String fileName) throws Exception {
        Path filePath = Paths.get(outputDir).resolve(fileName).normalize();
        Resource resource = new UrlResource(filePath.toUri());

        if (resource.exists() && resource.isReadable()) {
            return resource;
        } else {
            throw new FileNotFoundException("File not found: " + fileName);
        }
    }

    private double getTotalDuration(String filePath) {
        try {
            VideoInfo info = getVideoInformation(filePath);
            return info.getDurationSeconds();
        } catch (Exception e) {
            log.error("Error getting video duration: {}", e.getMessage());
            return 0;
        }
    }

    private VideoInfo parseVideoInfo(String jsonOutput) {
        try {
            JsonNode root = objectMapper.readTree(jsonOutput);
            VideoInfo info = new VideoInfo();

            // Parse format information
            JsonNode format = root.get("format");
            if (format != null) {
                info.setDurationSeconds(format.get("duration").asDouble());
                info.setFileSize(format.get("size").asLong());
                info.setFormat(format.get("format_name").asText());
            }

            // Parse stream information
            JsonNode streams = root.get("streams");
            if (streams != null && streams.isArray()) {
                for (JsonNode stream : streams) {
                    String codecType = stream.get("codec_type").asText();

                    if ("video".equals(codecType)) {
                        info.setVideoCodec(stream.get("codec_name").asText());
                        info.setWidth(stream.get("width").asInt());
                        info.setHeight(stream.get("height").asInt());

                        // Parse frame rate
                        String frameRateStr = stream.get("r_frame_rate").asText();
                        if (frameRateStr != null && frameRateStr.contains("/")) {
                            String[] parts = frameRateStr.split("/");
                            double numerator = Double.parseDouble(parts[0]);
                            double denominator = Double.parseDouble(parts[1]);
                            info.setFrameRate(denominator != 0 ? numerator / denominator : 0);
                        }
                    } else if ("audio".equals(codecType)) {
                        info.setAudioCodec(stream.get("codec_name").asText());
                    }
                }
            }

            log.info("Parsed video info - Duration: {}s, Size: {}x{}, Codec: {}",
                    info.getDurationSeconds(), info.getWidth(), info.getHeight(), info.getVideoCodec());

            return info;
        } catch (Exception e) {
            log.error("Error parsing video info JSON: {}", e.getMessage());
            log.debug("JSON output: {}", jsonOutput);

            // Return basic info with just duration if full parsing fails
            VideoInfo basicInfo = new VideoInfo();
            try {
                JsonNode root = objectMapper.readTree(jsonOutput);
                JsonNode format = root.get("format");
                if (format != null) {
                    basicInfo.setDurationSeconds(format.get("duration").asDouble());
                }
            } catch (Exception parseException) {
                log.error("Failed to parse even basic video info", parseException);
            }

            return basicInfo;
        }
    }

    public VideoInfo getVideoInfo(String videoId) throws Exception {
        // Assuming files are saved as videoId + extension
        File dir = new File(uploadDir);
        File[] files = dir.listFiles((d, name) -> name.startsWith(videoId));
        if (files != null && files.length > 0) {
            return getVideoInformation(files[0].getAbsolutePath());
        }
        throw new FileNotFoundException("Video not found: " + videoId);
    }
}