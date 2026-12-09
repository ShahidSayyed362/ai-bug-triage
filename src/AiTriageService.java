import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Integrates with the Google Gemini REST API using Java 17's built-in HttpClient
 * to automatically classify bug severity and suggest L1 troubleshooting steps & verification tests.
 */
public class AiTriageService {

    // Replace with your Gemini API key, or set GEMINI_API_KEY in .env / environment variables
    private static final String GEMINI_API_KEY = "YOUR_GEMINI_API_KEY";
    private static final String GEMINI_API_BASE =
            "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final String[] MODEL_CANDIDATES = {
            "gemini-2.5-flash",
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.5-flash",
            "gemini-flash-latest"
    };

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /**
     * Holds the parsed severity level and formatted AI triage guidance.
     */
    public static class TriageResult {
        private final String severity;
        private final String analysis;

        public TriageResult(String severity, String analysis) {
            this.severity = severity;
            this.analysis = analysis;
        }

        public String getSeverity() {
            return severity;
        }

        public String getAnalysis() {
            return analysis;
        }
    }

    /**
     * Sends the ticket title and description to Gemini for triage analysis.
     * Falls back gracefully if the API key is missing, offline, or returns an error.
     */
    public static TriageResult analyzeIssue(String title, String description) {
        String apiKey = resolveApiKey();
        if (apiKey == null || apiKey.isBlank() || "YOUR_GEMINI_API_KEY".equals(apiKey)) {
            return buildFallbackResult(title, description,
                    "Gemini API key is not configured (set GEMINI_API_KEY or update AiTriageService.java).");
        }

        try {
            String prompt = buildPrompt(title, description);
            String requestBody = "{"
                    + "\"contents\":[{"
                    + "\"parts\":[{\"text\":\"" + DatabaseHelper.escapeJson(prompt) + "\"}]"
                    + "}]"
                    + "}";

            HttpResponse<String> response = null;
            for (String model : MODEL_CANDIDATES) {
                String url = GEMINI_API_BASE + model + ":generateContent";
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(25))
                        .header("Content-Type", "application/json; charset=UTF-8")
                        .header("x-goog-api-key", apiKey)
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                        .build();

                response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status == 200) {
                    break;
                }
                System.err.println("[AiTriageService] Model " + model + " returned HTTP "
                        + status + ": " + response.body());
                // Stop immediately on auth/bad-request errors; otherwise fall back to next model
                if (status == 400 || status == 401 || status == 403) {
                    break;
                }
            }

            if (response == null || response.statusCode() != 200) {
                int code = (response != null) ? response.statusCode() : 0;
                return buildFallbackResult(title, description,
                        "Gemini API returned HTTP status " + code + ".");
            }

            String aiText = extractTextFromGeminiResponse(response.body());
            if (aiText == null || aiText.isBlank()) {
                return buildFallbackResult(title, description,
                        "Could not extract analysis text from Gemini response.");
            }

            String severity = extractSeverity(aiText);
            return new TriageResult(severity, aiText.trim());

        } catch (Exception e) {
            System.err.println("[AiTriageService] Gemini request failed: " + e.getMessage());
            return buildFallbackResult(title, description,
                    "AI service is currently unreachable (" + e.getClass().getSimpleName() + ").");
        }
    }

    private static String resolveApiKey() {
        return DatabaseHelper.getConfig("GEMINI_API_KEY", GEMINI_API_KEY);
    }

    private static String buildPrompt(String title, String description) {
        return "You are an expert IT Support & QA Triage Engineer. Analyze the following bug or IT support ticket "
                + "and respond concisely using the exact section headers below (plain text, no markdown code blocks):\n\n"
                + "Severity Level: <High | Medium | Low>\n\n"
                + "L1 Troubleshooting Steps:\n"
                + "1. <Step 1>\n"
                + "2. <Step 2>\n\n"
                + "Verification Test Cases (API/UI):\n"
                + "1. <Test Case 1>\n"
                + "2. <Test Case 2>\n\n"
                + "Issue Title: " + title + "\n"
                + "Issue Description: " + description;
    }

    /**
     * Pure Java string parser that extracts the final `"text"` string value inside Gemini's
     * JSON response (`candidates[0].content.parts`), skipping any earlier thinking parts and
     * properly unescaping JSON characters.
     */
    static String extractTextFromGeminiResponse(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        int candidatesIdx = json.indexOf("\"candidates\"");
        int searchStart = (candidatesIdx >= 0) ? candidatesIdx : 0;
        int finishIdx = json.indexOf("\"finishReason\"", searchStart);
        int searchEnd = (finishIdx > searchStart) ? finishIdx : json.length();

        String region = json.substring(searchStart, searchEnd);
        String quotedKey = "\"text\"";
        String lastText = null;

        int keyIdx = region.indexOf(quotedKey);
        while (keyIdx >= 0) {
            boolean isEscaped = keyIdx > 0 && region.charAt(keyIdx - 1) == '\\';
            if (!isEscaped) {
                int colonIdx = skipWhitespace(region, keyIdx + quotedKey.length());
                if (colonIdx < region.length() && region.charAt(colonIdx) == ':') {
                    int valueStart = skipWhitespace(region, colonIdx + 1);
                    if (valueStart < region.length() && region.charAt(valueStart) == '"') {
                        lastText = readJsonString(region, valueStart + 1);
                    }
                }
            }
            keyIdx = region.indexOf(quotedKey, keyIdx + quotedKey.length());
        }
        return lastText;
    }

    /**
     * Extracts the unescaped string value for a given JSON key starting at {@code searchFrom},
     * using pure Java string scanning without external JSON libraries.
     */
    public static String extractJsonStringField(String json, String fieldName, int searchFrom) {
        if (json == null || json.isEmpty() || fieldName == null || fieldName.isEmpty()) {
            return null;
        }

        String quotedKey = "\"" + fieldName + "\"";
        int keyIdx = json.indexOf(quotedKey, Math.max(0, searchFrom));
        while (keyIdx >= 0) {
            boolean isEscaped = keyIdx > 0 && json.charAt(keyIdx - 1) == '\\';
            if (!isEscaped) {
                int colonIdx = skipWhitespace(json, keyIdx + quotedKey.length());
                if (colonIdx < json.length() && json.charAt(colonIdx) == ':') {
                    int valueStart = skipWhitespace(json, colonIdx + 1);
                    if (valueStart < json.length() && json.charAt(valueStart) == '"') {
                        return readJsonString(json, valueStart + 1);
                    }
                }
            }
            keyIdx = json.indexOf(quotedKey, keyIdx + quotedKey.length());
        }
        return null;
    }

    private static int skipWhitespace(String s, int index) {
        while (index < s.length() && Character.isWhitespace(s.charAt(index))) {
            index++;
        }
        return index;
    }

    /**
     * Reads and unescapes a JSON string starting right after its opening quote.
     */
    private static String readJsonString(String json, int startIndex) {
        StringBuilder result = new StringBuilder();
        int i = startIndex;

        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '"') {
                return result.toString();
            }
            if (c == '\\' && i + 1 < json.length()) {
                char next = json.charAt(i + 1);
                switch (next) {
                    case '"'  -> { result.append('"');  i += 2; }
                    case '\\' -> { result.append('\\'); i += 2; }
                    case '/'  -> { result.append('/');  i += 2; }
                    case 'b'  -> { result.append('\b'); i += 2; }
                    case 'f'  -> { result.append('\f'); i += 2; }
                    case 'n'  -> { result.append('\n'); i += 2; }
                    case 'r'  -> { result.append('\r'); i += 2; }
                    case 't'  -> { result.append('\t'); i += 2; }
                    case 'u'  -> {
                        if (i + 5 < json.length()) {
                            String hex = json.substring(i + 2, i + 6);
                            try {
                                result.append((char) Integer.parseInt(hex, 16));
                                i += 6;
                            } catch (NumberFormatException ex) {
                                result.append("\\u");
                                i += 2;
                            }
                        } else {
                            result.append('\\');
                            i++;
                        }
                    }
                    default -> { result.append(next); i += 2; }
                }
            } else {
                result.append(c);
                i++;
            }
        }
        return result.toString();
    }

    /**
     * Extracts High, Medium, or Low severity from the AI response text.
     */
    private static String extractSeverity(String aiText) {
        String[] lines = aiText.split("\\R");
        for (String line : lines) {
            String lower = line.toLowerCase();
            if (lower.contains("severity")) {
                if (lower.contains("high") || lower.contains("critical") || lower.contains("p1")) {
                    return "High";
                }
                if (lower.contains("low") || lower.contains("minor") || lower.contains("p3")) {
                    return "Low";
                }
                if (lower.contains("medium") || lower.contains("moderate") || lower.contains("p2")) {
                    return "Medium";
                }
            }
        }
        // Secondary scan if no explicit "Severity" label line was matched
        String fullLower = aiText.toLowerCase();
        if (fullLower.contains("high")) {
            return "High";
        }
        if (fullLower.contains("low")) {
            return "Low";
        }
        return "Medium";
    }

    /**
     * Generates a clean, useful offline/fallback triage response when Gemini is unavailable.
     */
    private static TriageResult buildFallbackResult(String title, String description, String reason) {
        String combined = (title + " " + description).toLowerCase();
        String fallbackSeverity = "Medium";
        if (combined.contains("crash") || combined.contains("down") || combined.contains("500")
                || combined.contains("security") || combined.contains("data loss") || combined.contains("outage")) {
            fallbackSeverity = "High";
        } else if (combined.contains("typo") || combined.contains("alignment") || combined.contains("tooltip")) {
            fallbackSeverity = "Low";
        }

        String fallbackText = "[Offline / Fallback Triage Mode]\n"
                + "Note: " + reason + "\n\n"
                + "Severity Level: " + fallbackSeverity + "\n\n"
                + "L1 Troubleshooting Steps:\n"
                + "1. Reproduce the issue in a clean session, capture application/browser console logs, and verify recent deployments or config changes.\n"
                + "2. Check service health, network connectivity, and user permissions/session tokens related to \"" + title + "\".\n\n"
                + "Verification Test Cases (API/UI):\n"
                + "1. UI Test: Re-execute the reported user flow with valid inputs and confirm no errors or broken UI states occur.\n"
                + "2. API Test: Send the corresponding HTTP request and verify the expected status code, response payload, and error handling.";

        return new TriageResult(fallbackSeverity, fallbackText);
    }
}
