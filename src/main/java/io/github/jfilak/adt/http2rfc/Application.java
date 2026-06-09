package io.github.jfilak.adt.http2rfc;

import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sap.conn.jco.JCoDestination;
import com.sap.conn.jco.JCoDestinationManager;
import com.sap.conn.jco.JCoFunction;
import com.sap.conn.jco.JCoRepository;
import com.sap.conn.jco.JCoException;
import com.sap.conn.jco.JCoStructure;
import com.sap.conn.jco.JCoTable;
import com.sap.conn.jco.ext.Environment;

public final class Application {

    private static final Logger LOG = LoggerFactory.getLogger(Application.class);

    private static final String PORT_ENV = "HTTP2RFC_PORT";
    private static final int DEFAULT_PORT = 8080;
    private static final String ADT_PATH = "/sap/bc/adt/*";
    private static final String DESTINATION_NAME = "FROM ENV";

    private Application() {
    }

    public static void main(String[] args) {
        int port = resolvePort();
        Javalin app = create().start(port);
        LOG.info("adt-http2rfc-tunnel listening on http://0.0.0.0:{}", port);
        Runtime.getRuntime().addShutdownHook(new Thread(app::stop, "http2rfc-shutdown"));
    }

    private static void healthStatus(Context ctx) {
        try {
            JCoDestination destination = JCoDestinationManager.getDestination(DESTINATION_NAME);
            JCoRepository repository = destination.getRepository();
            JCoFunction function = repository.getFunction("RFC_PING");
            function.execute(destination);
            ctx.json(new HealthStatus("UP"));
        } catch (JCoException e) {
            LOG.warn("Health check failed", e);
            ctx.json(new HealthStatus("RFC_ERROR: " + e.getMessage()));
        }
    }

    static Javalin create() {
        JcoDestinationDataProvider provider = new JcoDestinationDataProvider();
        Environment.registerDestinationDataProvider(provider);

        return Javalin.create(cfg -> {
            cfg.startup.showJavalinBanner = false;
            cfg.routes.get("/health", Application::healthStatus);
            cfg.routes.get(ADT_PATH, Application::handleAdtRequest);
            cfg.routes.post(ADT_PATH, Application::handleAdtRequest);
            cfg.routes.put(ADT_PATH, Application::handleAdtRequest);
            cfg.routes.delete(ADT_PATH, Application::handleAdtRequest);
            cfg.routes.patch(ADT_PATH, Application::handleAdtRequest);
            cfg.routes.head(ADT_PATH, Application::handleAdtRequest);
            cfg.routes.options(ADT_PATH, Application::handleAdtRequest);
        });
    }

    private static void handleAdtRequest(Context ctx) {
        try {
            JCoDestination destination = JCoDestinationManager.getDestination(DESTINATION_NAME);
            JCoRepository repository = destination.getRepository();
            JCoFunction function = repository.getFunction("SADT_REST_RFC_ENDPOINT");

            if (function == null) {
                LOG.error("Function module SADT_REST_RFC_ENDPOINT not found");
                ctx.status(HttpStatus.INTERNAL_SERVER_ERROR);
                ctx.result("Function module SADT_REST_RFC_ENDPOINT not found in SAP system");
                return;
            }

            // 1. Map HTTP request to importing parameter REQUEST
            JCoStructure request = function.getImportParameterList().getStructure("REQUEST");

            // Set REQUEST_LINE (method, uri, version)
            JCoStructure requestLine = request.getStructure("REQUEST_LINE");
            requestLine.setValue("METHOD", ctx.method().name());

            String uri = ctx.path();
            String query = ctx.queryString();
            if (query != null && !query.isEmpty()) {
                uri = uri + "?" + query;
            }
            requestLine.setValue("URI", uri);
            requestLine.setValue("VERSION", "HTTP/1.1");

            // Set HEADER_FIELDS (table of name/value pairs)
            JCoTable headerFields = request.getTable("HEADER_FIELDS");
            ctx.headerMap().forEach((name, value) -> {
                headerFields.appendRow();
                headerFields.setValue("NAME", name);
                headerFields.setValue("VALUE", value);
            });

            // Set MESSAGE_BODY (raw bytes)
            byte[] body = ctx.bodyAsBytes();
            if (body != null && body.length > 0) {
                request.setValue("MESSAGE_BODY", body);
            }

            // 2. Execute the function module
            LOG.debug("Calling SADT_REST_RFC_ENDPOINT: {} {}", ctx.method(), uri);
            function.execute(destination);

            // 3. Map exporting parameter RESPONSE to HTTP response
            JCoStructure response = function.getExportParameterList().getStructure("RESPONSE");

            // Set HTTP status code from STATUS_LINE
            JCoStructure statusLine = response.getStructure("STATUS_LINE");
            int statusCode = Integer.parseInt(statusLine.getString("STATUS_CODE").trim());
            ctx.status(statusCode);

            // Set response headers from HEADER_FIELDS
            JCoTable responseHeaders = response.getTable("HEADER_FIELDS");
            for (int i = 0; i < responseHeaders.getNumRows(); i++) {
                responseHeaders.setRow(i);
                String name = responseHeaders.getString("NAME");
                String value = responseHeaders.getString("VALUE");
                ctx.header(name, value);
            }

            // Set response body from MESSAGE_BODY
            byte[] responseBody = response.getByteArray("MESSAGE_BODY");
            if (responseBody != null && responseBody.length > 0) {
                ctx.result(responseBody);
            }

        } catch (JCoException e) {
            LOG.error("RFC call to SADT_REST_RFC_ENDPOINT failed", e);
            ctx.status(HttpStatus.BAD_GATEWAY);
            ctx.result("RFC call failed: " + e.getMessage());
        } catch (NumberFormatException e) {
            LOG.error("Invalid status code in RFC response", e);
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR);
            ctx.result("Invalid status code in RFC response");
        }
    }

    private static int resolvePort() {
        String raw = System.getenv(PORT_ENV);
        if (raw == null || raw.isBlank()) {
            return DEFAULT_PORT;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            LOG.warn("Invalid {}={}, falling back to {}", PORT_ENV, raw, DEFAULT_PORT);
            return DEFAULT_PORT;
        }
    }

    record HealthStatus(String status) {
    }
}
