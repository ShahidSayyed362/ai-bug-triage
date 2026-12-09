import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

/**
 * REST API handler for `/api/tickets` supporting GET, POST, PUT, DELETE, and CORS preflight OPTIONS.
 */
public class TicketHandler implements HttpHandler {

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange.getResponseHeaders());
        String method = exchange.getRequestMethod().toUpperCase();

        // Handle browser CORS preflight request
        if ("OPTIONS".equals(method)) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        try {
            switch (method) {
                case "GET"    -> handleGet(exchange);
                case "POST"   -> handlePost(exchange);
                case "PUT"    -> handlePut(exchange);
                case "DELETE" -> handleDelete(exchange);
                default       -> sendJsonError(exchange, 405, "Method not allowed: " + method);
            }
        } catch (SQLException e) {
            System.err.println("[TicketHandler] Database error: " + e.getMessage());
            sendJsonError(exchange, 500, "Database error: " + e.getMessage());
        } catch (Exception e) {
            System.err.println("[TicketHandler] Unexpected error: " + e.getMessage());
            sendJsonError(exchange, 500, "Internal server error: " + e.getMessage());
        }
    }

    /**
     * GET /api/tickets -> returns all tickets ordered by newest first.
     */
    private void handleGet(HttpExchange exchange) throws IOException, SQLException {
        String ticketsJson = DatabaseHelper.getAllTicketsJson();
        sendJsonResponse(exchange, 200, ticketsJson);
    }

    /**
     * POST /api/tickets -> parses title & description, runs AI triage, saves to MySQL, returns 201 Created.
     */
    private void handlePost(HttpExchange exchange) throws IOException, SQLException {
        String body = readRequestBody(exchange.getRequestBody());
        if (body == null || body.isBlank()) {
            sendJsonError(exchange, 400, "Request body cannot be empty.");
            return;
        }

        String title = AiTriageService.extractJsonStringField(body, "title", 0);
        String description = AiTriageService.extractJsonStringField(body, "description", 0);

        if (title == null || title.isBlank()) {
            sendJsonError(exchange, 400, "Field 'title' is required.");
            return;
        }
        if (description == null || description.isBlank()) {
            sendJsonError(exchange, 400, "Field 'description' is required.");
            return;
        }

        title = title.trim();
        description = description.trim();
        if (title.length() > 255) {
            title = title.substring(0, 255);
        }

        AiTriageService.TriageResult triage = AiTriageService.analyzeIssue(title, description);
        int createdId = DatabaseHelper.insertTicket(
                title, description, triage.getSeverity(), triage.getAnalysis());

        String responseJson = "{"
                + "\"id\":" + createdId + ","
                + "\"title\":\"" + DatabaseHelper.escapeJson(title) + "\","
                + "\"description\":\"" + DatabaseHelper.escapeJson(description) + "\","
                + "\"severity\":\"" + DatabaseHelper.escapeJson(triage.getSeverity()) + "\","
                + "\"ai_analysis\":\"" + DatabaseHelper.escapeJson(triage.getAnalysis()) + "\","
                + "\"status\":\"OPEN\""
                + "}";

        sendJsonResponse(exchange, 201, responseJson);
    }

    /**
     * PUT /api/tickets?id={id} -> marks the specified ticket as RESOLVED.
     */
    private void handlePut(HttpExchange exchange) throws IOException, SQLException {
        Integer id = parseTicketId(exchange);
        if (id == null) {
            return; // 400 response already sent
        }

        boolean updated = DatabaseHelper.updateTicketStatus(id, "RESOLVED");
        if (!updated) {
            sendJsonError(exchange, 404, "Ticket not found with id: " + id);
            return;
        }

        String responseJson = "{\"message\":\"Ticket marked as RESOLVED\",\"id\":" + id + ",\"status\":\"RESOLVED\"}";
        sendJsonResponse(exchange, 200, responseJson);
    }

    /**
     * DELETE /api/tickets?id={id} -> deletes the specified ticket from MySQL.
     */
    private void handleDelete(HttpExchange exchange) throws IOException, SQLException {
        Integer id = parseTicketId(exchange);
        if (id == null) {
            return; // 400 response already sent
        }

        boolean deleted = DatabaseHelper.deleteTicket(id);
        if (!deleted) {
            sendJsonError(exchange, 404, "Ticket not found with id: " + id);
            return;
        }

        String responseJson = "{\"message\":\"Ticket deleted successfully\",\"id\":" + id + "}";
        sendJsonResponse(exchange, 200, responseJson);
    }

    /**
     * Extracts and validates the integer `id` query parameter from `/api/tickets?id={id}`.
     */
    private Integer parseTicketId(HttpExchange exchange) throws IOException {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null || query.isBlank()) {
            sendJsonError(exchange, 400, "Missing required query parameter: id");
            return null;
        }

        for (String param : query.split("&")) {
            String[] pair = param.split("=", 2);
            if (pair.length == 2 && "id".equals(URLDecoder.decode(pair[0], StandardCharsets.UTF_8))) {
                String rawValue = URLDecoder.decode(pair[1], StandardCharsets.UTF_8).trim();
                try {
                    int id = Integer.parseInt(rawValue);
                    if (id <= 0) {
                        sendJsonError(exchange, 400, "Ticket id must be a positive integer.");
                        return null;
                    }
                    return id;
                } catch (NumberFormatException e) {
                    sendJsonError(exchange, 400, "Invalid numeric id: " + rawValue);
                    return null;
                }
            }
        }

        sendJsonError(exchange, 400, "Missing required query parameter: id");
        return null;
    }

    private void addCorsHeaders(Headers headers) {
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type");
        headers.set("Content-Type", "application/json; charset=UTF-8");
    }

    private String readRequestBody(InputStream inputStream) throws IOException {
        return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
    }

    private void sendJsonError(HttpExchange exchange, int statusCode, String message) throws IOException {
        String errorJson = "{\"error\":\"" + DatabaseHelper.escapeJson(message) + "\"}";
        sendJsonResponse(exchange, statusCode, errorJson);
    }

    private void sendJsonResponse(HttpExchange exchange, int statusCode, String jsonBody) throws IOException {
        byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}

