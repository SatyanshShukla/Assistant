package org.example.controller;

import org.example.service.AssistantService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
public class AssistantController {

    private final AssistantService service;

    public AssistantController(AssistantService service) {
        this.service = service;
    }

    @PostMapping("/question")
    public ResponseEntity<Map<String, String>> receiveQuestion(@RequestParam("image") MultipartFile image) {
        try {
            String answer = service.processImage(image);
            return ResponseEntity.ok(Map.of("status", "processed", "question", service.getLatestQuestion(), "answer", answer));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("status", "error", "message", e.getMessage()));
        }
    }

    @PostMapping("/question/audio")
    public ResponseEntity<Map<String, String>> receiveAudio(@RequestParam("audio") MultipartFile audio) {
        try {
            String answer = service.processAudio(audio);
            return ResponseEntity.ok(Map.of("status", "processed", "question", service.getLatestQuestion(), "answer", answer));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("status", "error", "message", e.getMessage()));
        }
    }

    @GetMapping("/answer")
    public ResponseEntity<Map<String, String>> getLatestAnswer() {
        String answer = service.getLatestAnswer();
        String question = service.getLatestQuestion();
        if (answer == null) {
            return ResponseEntity.ok(Map.of("status", "waiting", "message", "No answer yet"));
        }
        return ResponseEntity.ok(Map.of(
                "status", "ready",
                "question", question,
                "answer", answer,
                "timestamp", String.valueOf(service.getLastUpdated())
        ));
    }
}