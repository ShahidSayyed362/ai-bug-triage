import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

/**
 * Entry point for the AI-Powered IT Support & Bug Triage Assistant backend server.
 * Starts an embedded Java HttpServer on port 8080 and routes `/api/tickets` to {@link TicketHandler}.
 */
public class Main {

    private static final int PORT = 8080;

    public static void main(String[] args) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
            server.createContext("/api/tickets", new TicketHandler());
            server.setExecutor(Executors.newFixedThreadPool(8));
            server.start();

            System.out.println("==========================================================");
            System.out.println(" AI-Powered IT Support & Bug Triage Assistant");
            System.out.println("==========================================================");
            System.out.println(" Server running at   : http://localhost:" + PORT);
            System.out.println(" REST API endpoint   : http://localhost:" + PORT + "/api/tickets");
            System.out.println(" Supported methods   : GET, POST, PUT, DELETE, OPTIONS");
            System.out.println(" Frontend UI         : Open frontend/index.html in browser");
            System.out.println(" Press Ctrl+C to stop the server.");
            System.out.println("==========================================================");
        } catch (IOException e) {
            System.err.println("[Main] Failed to start HTTP server on port " + PORT + ": " + e.getMessage());
            System.exit(1);
        }
    }
}

