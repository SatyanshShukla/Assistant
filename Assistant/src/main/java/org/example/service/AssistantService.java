package org.example.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;

@Service
public class AssistantService {

    @Value("${gemini.api.key}")
    private String geminiKey;

    // --- OpenAI (uncomment below and comment out geminiKey above to use OpenAI instead) ---
    // @Value("${openai.api.key}")
    // private String openAiKey;

    private static final String[] GEMINI_MODELS = {
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-1.5-flash"
    };

    private volatile String latestAnswer;
    private volatile String latestQuestion;
    private volatile long lastUpdated = 0;

    public long getLastUpdated() {
        return lastUpdated;
    }

    public String processImage(MultipartFile image) {
        try {
            byte[] imageBytes = image.getBytes();
            String base64Image = Base64.getEncoder().encodeToString(imageBytes);
            String mimeType = image.getContentType() != null ? image.getContentType() : "image/jpeg";

            System.out.println("[IMAGE] Received image: " + imageBytes.length + " bytes, mimeType: " + mimeType);

            String requestBody = """
 {
 "contents": [{
 "parts": [
 {"text": "Read the question from this image and provide a clear, concise answer. If there are multiple questions, answer all of them."},
 {"inline_data": {"mime_type": "%s", "data": "%s"}}
 ]
 }]
 }
 """.formatted(mimeType, base64Image);

            String answer = callGemini(requestBody);

            if (answer.equals(latestAnswer)) {
                System.out.println("[IMAGE] Same answer as before, no update.");
                return latestAnswer;
            }

            latestQuestion = "[Image Question]";
            latestAnswer = answer;
            lastUpdated = System.currentTimeMillis();
            System.out.println("[IMAGE] Answer: " + answer.substring(0, Math.min(100, answer.length())));
            return latestAnswer;
        } catch (Exception e) {
            System.out.println("[IMAGE] Error: " + e.getMessage());
            return "Error processing image: " + e.getMessage();
        }
    }

    public String processAudio(MultipartFile audio) {
        try {
            byte[] audioBytes = audio.getBytes();
            String base64Audio = Base64.getEncoder().encodeToString(audioBytes);
            String mimeType = audio.getContentType() != null ? audio.getContentType() : "audio/webm";

            System.out.println("[AUDIO] Received audio: " + audioBytes.length + " bytes, mimeType: " + mimeType);

            latestQuestion = "[Audio Question]";
            latestAnswer = askAIWithAudio(base64Audio, mimeType);
            lastUpdated = System.currentTimeMillis();
            System.out.println("[AUDIO] Answer: " + latestAnswer);
            return latestAnswer;
        } catch (Exception e) {
            System.out.println("[AUDIO] Error: " + e.getMessage());
            return "Error processing audio: " + e.getMessage();
        }
    }

    private String askAI(String question) {
        try {
            String escaped = question.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
            String requestBody = """
 {
 "contents": [{"parts": [{"text": "%s"}]}]
 }
 """.formatted(escaped);
            return callGemini(requestBody);
        } catch (Exception e) {
            System.out.println("[TEXT] Error: " + e.getMessage());
            return "Error: " + e.getMessage();
        }
    }

    private String askAIWithAudio(String base64Audio, String mimeType) {
        try {
            String requestBody = """
 {
 "contents": [{
 "parts": [
 {"text": "Listen to this audio and answer the question being asked.
 When asked to code provide well formatted code in java with explanation at last.
 Provide a clear and concise answer."},
 {"inline_data": {"mime_type": "%s", "data": "%s"}}
 ]
 }]
 }
 """.formatted(mimeType, base64Audio);
            return callGemini(requestBody);
        } catch (Exception e) {
            System.out.println("[AUDIO] Error in askAIWithAudio: " + e.getMessage());
            return "Error: " + e.getMessage();
        }
    }

    private String callGemini(String requestBody) {
        try {
            HttpClient client = HttpClient.newHttpClient();
            HttpResponse<String> response = null;

            for (String model : GEMINI_MODELS) {
                String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + geminiKey;

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                        .build();

                for (int attempt = 0; attempt < 3; attempt++) {
                    try {
                        response = client.send(request, HttpResponse.BodyHandlers.ofString());
                        if (response.statusCode() == 200) {
                            System.out.println("[GEMINI] Success with model: " + model);
                            return extractTextFromResponse(response.body());
                        }
                        if (response.statusCode() == 429 || response.statusCode() == 503) {
                            System.out.println("[GEMINI] " + model + " busy (" + response.statusCode() + "), attempt " + (attempt + 1));
                            Thread.sleep(2000);
                        } else {
                            System.out.println("[GEMINI] " + model + " returned status " + response.statusCode());
                            break;
                        }
                    } catch (Exception e) {
                        System.out.println("[GEMINI] Network error with " + model + ": " + e.getMessage());
                        Thread.sleep(1000);
                    }
                }
                System.out.println("[GEMINI] " + model + " failed, trying next model...");
            }

            String lastBody = response != null ? response.body() : "No response received";
            System.out.println("[GEMINI] All models failed. Last: " + lastBody.substring(0, Math.min(300, lastBody.length())));
            return "All AI models are currently busy. Please try again in a few seconds.";
        } catch (Exception e) {
            System.out.println("[GEMINI] Unexpected error: " + e.getMessage());
            return "AI service error: " + e.getMessage();
        }
    }

    private String extractTextFromResponse(String body) {
        String marker = "\"text\": \"";
        int textIdx = body.indexOf(marker);
        if (textIdx == -1) {
            marker = "\"text\":\"";
            textIdx = body.indexOf(marker);
            if (textIdx == -1) return "AI could not generate an answer. Response: " + body;
        }
        textIdx += marker.length();

        StringBuilder result = new StringBuilder();
        for (int i = textIdx; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c == '\\' && i + 1 < body.length()) {
                char next = body.charAt(i + 1);
                switch (next) {
                    case '"' -> { result.append('"'); i++; }
                    case 'n' -> { result.append('\n'); i++; }
                    case 't' -> { result.append('\t'); i++; }
                    case 'r' -> { result.append('\r'); i++; }
                    case 'b' -> { result.append('\b'); i++; }
                    case 'f' -> { result.append('\f'); i++; }
                    case '/' -> { result.append('/'); i++; }
                    case '\\' -> { result.append('\\'); i++; }
                    case 'u' -> {
                        if (i + 5 < body.length()) {
                            String hex = body.substring(i + 2, i + 6);
                            result.append((char) Integer.parseInt(hex, 16));
                            i += 5;
                        } else {
                            result.append(c);
                        }
                    }
                    default -> result.append(c);
                }
            } else if (c == '"') {
                break;
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

    // ========================== OpenAI (Commented Out) ==========================
    // To use OpenAI instead: uncomment this method, comment out the Gemini askAI above,
    // and swap the @Value fields at the top of this class.
    //
    // private String askAI(String question) throws Exception {
    // String requestBody = """
    // {
    // "model": "gpt-4o-mini",
    // "messages": [{"role": "user", "content": "%s"}],
    // "max_tokens": 1000
    // }
    // """.formatted(question.replace("\"", "\\\"").replace("\n", "\\n"));
    //
    // HttpRequest request = HttpRequest.newBuilder()
    // .uri(URI.create("https://api.openai.com/v1/chat/completions"))
    // .header("Content-Type", "application/json")
    // .header("Authorization", "Bearer " + openAiKey)
    // .POST(HttpRequest.BodyPublishers.ofString(requestBody))
    // .build();
    //
    // HttpResponse<String> response = HttpClient.newHttpClient()
    // .send(request, HttpResponse.BodyHandlers.ofString());
    //
    // return extractTextFromResponse(response.body());
    // }

    public String getLatestAnswer() {
        return latestAnswer;
    }

    public String getLatestQuestion() {
        return latestQuestion;
    }
}