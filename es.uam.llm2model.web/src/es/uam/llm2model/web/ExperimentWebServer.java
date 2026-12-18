package es.uam.llm2model.web;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import es.uam.llm.LLMProvider;
import es.uam.llm2model.Main;
import es.uam.llm2model.Main.ExperimentPlan;
import es.uam.llm2model.Main.LLMConfig;
import es.uam.llm2model.Parallelism;
import es.uam.llm2model.experiment.BatchResume;
import es.uam.llm2model.experiment.exporter.ExperimentCSVExporter;
import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.pipeline.formatter.FormatterFactory;

/**
 * Web interface to run the experiments of {@link Main}: a form with the parameters of
 * an {@link ExperimentPlan} and a live report with the rows written to the results CSV.
 * <p>
 * Usage: {@code ExperimentWebServer [port] [--outputs <folder>]} (defaults: 8080 and "outputs"),
 * then open http://localhost:8080/. Each batch writes its results.csv, metamodels and one folder
 * per run, named after its ID, into a new {@code <outputs folder>/yyyy-MM-dd_HH-mm-ss/} folder.
 * <p>
 * The server only listens on the loopback interface and only accepts requests from its own page.
 */
public class ExperimentWebServer {

    private static final int DEFAULT_PORT = 8080;
    private static final String PAGE_RESOURCE = "web/index.html";

    private final ObjectMapper mapper = new ObjectMapper();
    private final int port;
    private final Path outputsRoot;
    private ExperimentJob job;

    // ==========================
    // Request / response bodies
    // ==========================

    /** @param reasoning whether the LLM reasons before answering; null leaves the default of the provider */
    public record LlmDto(String provider, String modelName, boolean temperatureAllowed, Boolean reasoning) { }

    public record FormatDto(String input, String output) { }

    public record PlanDto(List<LlmDto> llms, List<String> metamodelNames, List<FormatDto> formats,
            List<Integer> instances, List<Double> temperatures,
            int numRuns, int timeoutSeconds,
            @JsonDeserialize(using = ParallelismReader.class) Set<Parallelism> parallelism,	// null: no parallel calls
            boolean saveMetamodel, boolean saveModel, boolean saveResponse, boolean savePrompt) { }

    /**
     * @param plan        the plan of the form, for a batch that did not save its plan; may be null
     * @param parallelism the loops whose LLM calls run in parallel; null keeps the ones of the plan
     */
    public record ResumeRequest(PlanDto plan, Set<Parallelism> parallelism) { }

    /**
     * Reads the parallel loops, either as a list or as a name that joins them
     * ("NONE", "FORMATS", "FORMATS_RUNS", "METAMODELS_FORMATS_RUNS" or "ALL").
     */
    public static class ParallelismReader extends JsonDeserializer<Set<Parallelism>> {
        @Override
        public Set<Parallelism> deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode value = parser.readValueAsTree();
            Set<Parallelism> marked = EnumSet.noneOf(Parallelism.class);
            if (value.isArray()) {
                for (JsonNode loop : value) marked.add(Parallelism.valueOf(loop.asText()));
            } else if (value.asText().equals("ALL")) {
                marked.addAll(EnumSet.allOf(Parallelism.class));
            } else if (!value.asText().equals("NONE")) {
                for (String loop : value.asText().split("_")) marked.add(Parallelism.valueOf(loop));
            }
            return marked;
        }
    }

    /** Temperature used when none is given. */
    private static final List<Double> DEFAULT_TEMPERATURES = List.of(0.0);

    public static void main(String[] args) throws IOException {
        int port = DEFAULT_PORT;
        Path outputsRoot = Path.of("outputs");
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--outputs") && i + 1 < args.length) {
                outputsRoot = Path.of(args[++i]);
            } else {
                port = Integer.parseInt(args[i]);
            }
        }
        new ExperimentWebServer(port, outputsRoot).start();
    }

    public ExperimentWebServer(int port, Path outputsRoot) {
        this.port = port;
        this.outputsRoot = outputsRoot;
    }

    public void start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this::handle);
        server.start();
        System.out.println("Experiment web interface: http://localhost:" + port + "/");
        System.out.println("Each batch is saved in a new date-time folder of " + outputsRoot.toAbsolutePath());
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!isLocalHost(exchange.getRequestHeaders().getFirst("Host"))) {
                send(exchange, 403, "text/plain", "Forbidden host");
                return;
            }
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();

            if (method.equals("POST") && !isSameOriginJson(exchange)) {
                send(exchange, 403, "text/plain", "Requests must come from this page");
                return;
            }

            switch (method + " " + path) {
                case "GET /", "GET /index.html" -> send(exchange, 200, "text/html; charset=utf-8", page());
                case "GET /charts.js" -> send(exchange, 200, "text/javascript; charset=utf-8", charts("charts.js"));
                case "GET /charts.css" -> send(exchange, 200, "text/css; charset=utf-8", charts("charts.css"));
                case "GET /api/options" -> sendJson(exchange, 200, options());
                case "GET /api/status" -> sendJson(exchange, 200, status(exchange));
                case "GET /api/results.csv" -> sendCsv(exchange);
                case "POST /api/check" -> checkPlan(exchange);
                case "POST /api/run" -> startJob(exchange);
                case "POST /api/resume/check" -> checkResume(exchange);
                case "POST /api/resume" -> resumeJob(exchange);
                case "POST /api/cancel" -> cancelJob(exchange);
                default -> {
                    if (method.equals("GET") && path.startsWith("/api/runs/")) {
                        sendRun(exchange, path.substring("/api/runs/".length()));
                    } else {
                        send(exchange, 404, "text/plain", "Not found");
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

	/** The plan offered by the form: the experiment of the paper. */
	public static ExperimentPlan defaultPlan() {
		return Main.paperPlan();
	}

    // ==========================
    // API
    // ==========================

    private Map<String, Object> options() {
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("providers", Arrays.stream(LLMProvider.values()).map(Enum::name).toList());
        options.put("inputFormats", Arrays.stream(RepresentationFormat.values())
                .filter(ExperimentWebServer::supportsInput).map(Enum::name).toList());
        options.put("outputFormats", Arrays.stream(RepresentationFormat.values())
                .filter(ExperimentWebServer::supportsOutput).map(Enum::name).toList());
        Map<String, String> displayNames = new LinkedHashMap<>();
        for (RepresentationFormat f : RepresentationFormat.values()) displayNames.put(f.name(), f.getDisplayName());
        options.put("formatNames", displayNames);
        options.put("metamodels", availableMetamodels());
        options.put("csvColumns", ExperimentCSVExporter.HEADER_COLUMNS);
        options.put("defaults", toDto(defaultPlan()));
        options.put("outputsRoot", outputsRoot.toAbsolutePath().toString());
        return options;
    }

    private synchronized Map<String, Object> status(HttpExchange exchange) {
        if (job == null) return Map.of("state", "IDLE");
        return job.status(intParam(exchange, "since", 0));
    }

    private synchronized void startJob(HttpExchange exchange) throws IOException {
        if (job != null && job.isActive()) {
            sendJson(exchange, 409, Map.of("error", "An experiment batch is already running"));
            return;
        }
        ExperimentPlan plan;
        try {
            PlanDto dto = mapper.readValue(exchange.getRequestBody(), PlanDto.class);
            plan = toPlan(dto);
        } catch (Exception e) {
            sendJson(exchange, 400, Map.of("error", e.getMessage() == null ? e.toString() : e.getMessage()));
            return;
        }
        job = new ExperimentJob(plan, outputsRoot, planJson(plan));
        job.start();
        sendJson(exchange, 202, Map.of("totalRuns", ExperimentJob.countRuns(plan)));
    }

    private String planJson(ExperimentPlan plan) throws IOException {
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(toDto(plan));
    }

    /** A batch to continue and its plan: the saved one or, if none, the one of the form. */
    private record Resumption(BatchResume resume, ExperimentPlan plan, boolean savedPlan) { }

    /**
     * @param formPlan the plan to use if the batch did not save its plan
     * @return null if the batch did not save its plan and no plan is given
     * @throws IllegalArgumentException if the CSV does not follow the plan
     */
    private Resumption resumption(Path batch, PlanDto formPlan) throws IOException {
        Path planFile = batch.resolve(ExperimentJob.PLAN_FILE);
        boolean savedPlan = Files.exists(planFile);
        PlanDto dto = savedPlan ? mapper.readValue(planFile.toFile(), PlanDto.class) : formPlan;
        if (dto == null) return null;
        ExperimentPlan plan = toPlan(dto);
        return new Resumption(BatchResume.of(batch, Main.runIds(plan), !savedPlan), plan, savedPlan);
    }

    /** What continuing the latest batch would do, or why it cannot be continued. */
    private synchronized void checkResume(HttpExchange exchange) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("active", job != null && job.isActive());
        try {
            PlanDto formPlan = mapper.readValue(exchange.getRequestBody(), ResumeRequest.class).plan();
            Path batch = BatchResume.latestBatch(outputsRoot).orElse(null);
            body.put("batch", batch == null ? null : batch.getFileName().toString());
            if (batch != null && !(boolean) body.get("active")) describeResume(body, batch, formPlan);
        } catch (Exception e) {
            body.put("error", e.getMessage() == null ? e.toString() : e.getMessage());
        }
        sendJson(exchange, 200, body);
    }

    private void describeResume(Map<String, Object> body, Path batch, PlanDto formPlan) throws IOException {
        Resumption resumption = resumption(batch, formPlan);
        if (resumption == null) {
            List<List<String>> rows = ExperimentCSVExporter.readResults(batch.resolve(BatchResume.RESULTS_FILE)).rows();
            body.put("needsPlan", true);
            body.put("rows", rows.size());
            return;
        }
        BatchResume resume = resumption.resume();
        body.put("savedPlan", resumption.savedPlan());
        body.put("plan", toDto(resumption.plan()));
        body.put("rows", resume.rows().size());
        body.put("lastRunId", resume.lastRunId());
        body.put("nextRunId", resume.nextRunId());
        body.put("totalRuns", resume.totalRuns());
        body.put("remainingRuns", resume.remainingRuns());
        body.put("missingRuns", resume.missingRuns());
        body.put("lastRowCut", resume.lastRowCut());
        body.put("lastFailedCalls", resume.lastFailedCalls());
        body.put("leftoverFolders", resume.leftoverFolders().stream().map(folder -> folder.getFileName().toString()).toList());
    }

    /** Continues the latest batch after the last row of its results.csv. */
    private synchronized void resumeJob(HttpExchange exchange) throws IOException {
        if (job != null && job.isActive()) {
            sendJson(exchange, 409, Map.of("error", "An experiment batch is already running"));
            return;
        }
        Resumption resumption;
        Set<Parallelism> parallelism;
        try {
            ResumeRequest request = mapper.readValue(exchange.getRequestBody(), ResumeRequest.class);
            PlanDto formPlan = request.plan();
            parallelism = request.parallelism();
            Path batch = BatchResume.latestBatch(outputsRoot).orElseThrow(() -> new IllegalArgumentException("There is no batch to continue"));
            resumption = resumption(batch, formPlan);
            if (resumption == null) throw new IllegalArgumentException("This batch did not save its plan: a plan is needed");
            if (resumption.resume().remainingRuns() == 0) throw new IllegalArgumentException("This batch is already complete");
        } catch (Exception e) {
            sendJson(exchange, 409, Map.of("error", e.getMessage() == null ? e.toString() : e.getMessage()));
            return;
        }
        ExperimentPlan plan = parallelism == null ? resumption.plan() : resumption.plan().withParallelism(parallelism);
        job = new ExperimentJob(plan, resumption.resume(), planJson(plan));
        job.start();
        sendJson(exchange, 202, Map.of("totalRuns", resumption.resume().totalRuns(), "remainingRuns", resumption.resume().remainingRuns()));
    }

    /** The numbers of instances of the plan that its metamodels cannot meet. */
    private void checkPlan(HttpExchange exchange) throws IOException {
        ExperimentPlan plan;
        try {
            plan = toPlan(mapper.readValue(exchange.getRequestBody(), PlanDto.class));
        } catch (Exception e) {
            sendJson(exchange, 400, Map.of("error", e.getMessage() == null ? e.toString() : e.getMessage()));
            return;
        }
        Main.FeasibilityReport report = Main.feasibilityReport(plan);
        sendJson(exchange, 200, Map.of("warnings", report.warnings()));
    }

    private synchronized void cancelJob(HttpExchange exchange) throws IOException {
        if (job != null) job.cancel();
        sendJson(exchange, 202, Map.of("cancelled", job != null));
    }

    private synchronized void sendRun(HttpExchange exchange, String index) throws IOException {
        ExperimentJob.Row row = null;
        try {
            if (job != null) row = job.row(Integer.parseInt(index));
        } catch (NumberFormatException e) {
            // answered with 404 below
        }
        if (row == null) {
            sendJson(exchange, 404, Map.of("error", "No such run"));
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("values", row.values());
        body.put("prompt", row.prompt());
        body.put("response", row.response());
        body.put("error", row.error());
        body.put("exception", row.exception());
        sendJson(exchange, 200, body);
    }

    /** The rows of the current batch, escaped exactly like the results CSV. */
    private synchronized void sendCsv(HttpExchange exchange) throws IOException {
        StringBuilder csv = new StringBuilder(String.join(",", ExperimentCSVExporter.HEADER_COLUMNS)).append("\n");
        if (job != null) {
            for (List<String> row : job.csvRows()) {
                csv.append(String.join(",", row.stream().map(ExperimentCSVExporter::csv).toList())).append("\n");
            }
        }
        String batch = job == null || job.outputDirectoryName() == null ? "results" : job.outputDirectoryName() + "_results";
        exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"" + batch + ".csv\"");
        send(exchange, 200, "text/csv; charset=utf-8", csv.toString());
    }

    // ==========================
    // Plan conversion and validation
    // ==========================

    private static PlanDto toDto(ExperimentPlan plan) {
        return new PlanDto(
                plan.llms().stream().map(l -> new LlmDto(l.provider().name(), l.modelName(), l.temperatureAllowed(), l.reasoning())).toList(),
                plan.metamodelNames(),
                plan.formats().stream().map(f -> new FormatDto(f.getKey().name(), f.getValue().name())).toList(),
                plan.instances(), orDefaultTemperatures(plan.temperatures()),
                plan.numRuns(), plan.timeoutSeconds(), plan.parallelism(),
                plan.saveMetamodel(), plan.saveModel(), plan.saveResponse(), plan.savePrompt());
    }

    private static List<Double> orDefaultTemperatures(List<Double> temperatures) {
        return temperatures == null || temperatures.isEmpty() ? DEFAULT_TEMPERATURES : List.copyOf(temperatures);
    }

    private static ExperimentPlan toPlan(PlanDto dto) {
        require(dto.llms() != null && !dto.llms().isEmpty(), "Add at least one LLM");
        require(dto.metamodelNames() != null && !dto.metamodelNames().isEmpty(), "Select at least one metamodel");
        require(dto.formats() != null && !dto.formats().isEmpty(), "Add at least one format pair");
        require(dto.instances() != null && !dto.instances().isEmpty(), "Enter at least one number of instances");
        require(dto.instances().stream().allMatch(i -> i != null && i > 0), "Instances must be > 0");
        require(dto.numRuns() > 0, "Runs per configuration must be > 0");
        require(dto.timeoutSeconds() > 0, "Timeout must be > 0");

        List<LLMConfig> llms = new ArrayList<>();
        for (LlmDto l : dto.llms()) {
            require(l.modelName() != null && !l.modelName().isBlank(), "Every LLM needs a model name");
            llms.add(new LLMConfig(LLMProvider.valueOf(l.provider()), l.modelName().trim(), l.temperatureAllowed(), l.reasoning()));
        }

        Set<String> metamodels = availableMetamodels();
        for (String m : dto.metamodelNames()) {
            require(metamodels.isEmpty() || metamodels.contains(m), "Unknown metamodel: " + m);
        }

        List<Map.Entry<RepresentationFormat, RepresentationFormat>> formats = new ArrayList<>();
        for (FormatDto f : dto.formats()) {
            RepresentationFormat input = RepresentationFormat.valueOf(f.input());
            RepresentationFormat output = RepresentationFormat.valueOf(f.output());
            require(supportsInput(input), "Unsupported metamodel (input) format: " + input.getDisplayName());
            require(supportsOutput(output), "Unsupported model (output) format: " + output.getDisplayName());
            formats.add(Map.entry(input, output));
        }

        return new ExperimentPlan(llms, List.copyOf(dto.metamodelNames()), formats,
                List.copyOf(dto.instances()),
                orDefaultTemperatures(dto.temperatures()),
                dto.numRuns(), dto.timeoutSeconds(), dto.parallelism(),
                false, true, true,	// printPrompt, printResponse, printModel
                false, false,		// printRunId, printResult
                dto.saveMetamodel(), dto.saveModel(), dto.saveResponse(), dto.savePrompt(),
                true);				// debug
    }

    private static boolean supportsInput(RepresentationFormat format) {
        try {
            FormatterFactory.from(format).create();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean supportsOutput(RepresentationFormat format) {
        try {
            ExtractorFactory.from(format).create();
            FormatValidatorFactory.from(format).create();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Metamodel names (without .ecore) found in the "metamodels" folder of the classpath. */
    private static Set<String> availableMetamodels() {
        Set<String> names = new TreeSet<>();
        try {
            URL url = Thread.currentThread().getContextClassLoader().getResource("metamodels");
            if (url != null && "file".equals(url.getProtocol())) {
                try (Stream<Path> files = Files.list(Path.of(url.toURI()))) {
                    files.map(p -> p.getFileName().toString())
                         .filter(n -> n.endsWith(".ecore"))
                         .forEach(n -> names.add(n.substring(0, n.length() - ".ecore".length())));
                }
            }
        } catch (IOException | URISyntaxException e) {
            // no listing: the name is checked when the metamodel is loaded
        }
        return names;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }

    // ==========================
    // HTTP helpers
    // ==========================

    private String page() throws IOException {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(PAGE_RESOURCE)) {
            if (in != null) return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        // not in the classpath: read it from the project
        return Files.readString(Path.of("resources", PAGE_RESOURCE));
    }

    /** A file of the charts, from the classpath or, if missing, from the resources folder. */
    private String charts(String file) throws IOException {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream("web/" + file)) {
            if (in != null) return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        return Files.readString(Path.of("resources", "web", file));
    }

    private boolean isLocalHost(String hostHeader) {
        if (hostHeader == null) return false;
        String host = hostHeader.replaceFirst(":\\d+$", "");
        return host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]");
    }

    /** Blocks cross-site requests: JSON body and, when sent, an Origin of this server. */
    private boolean isSameOriginJson(HttpExchange exchange) {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase().startsWith("application/json")) return false;
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin == null) return true;
        try {
            URI uri = new URI(origin);
            return isLocalHost(uri.getHost() == null ? "" : uri.getHost()) && uri.getPort() == port;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static int intParam(HttpExchange exchange, String name, int defaultValue) {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null) return defaultValue;
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].equals(name)) {
                try {
                    return Math.max(0, Integer.parseInt(kv[1]));
                } catch (NumberFormatException e) {
                    return defaultValue;
                }
            }
        }
        return defaultValue;
    }

    private void sendJson(HttpExchange exchange, int code, Object body) throws IOException {
        send(exchange, code, "application/json; charset=utf-8", mapper.writeValueAsString(body));
    }

    private static void send(HttpExchange exchange, int code, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
