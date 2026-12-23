package com.alexu.dispatch.service;

import com.alexu.dispatch.dto.AdminDtos;
import com.alexu.dispatch.exception.BadRequestException;
import com.alexu.dispatch.exception.ConflictException;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Launches whitelisted Phase 2 load-test scripts (SMOKE, BASELINE, STRESS, SPIKE)
 * directly from the Admin Live Web Map console without exposing arbitrary shell execution.
 */
@Service
public class LoadTestRunnerService {

    private static final Logger log = LoggerFactory.getLogger(LoadTestRunnerService.class);
    private static final int MAX_LOG_LINES = 100;

    private static final Map<String, String> ALLOWED_SCRIPTS = Map.of(
            "SMOKE", "stress_test/scripts/run_smoke.sh",
            "BASELINE", "stress_test/scripts/run_baseline.sh",
            "STRESS", "stress_test/scripts/run_stress.sh",
            "SPIKE", "stress_test/scripts/run_spike.sh"
    );

    private final String dbUser;
    private final String dbPassword;
    private final String dbName;
    private final int serverPort;

    private final Object lock = new Object();
    private Process currentProcess;
    private String currentTier;
    private Instant startedAt;
    private Instant finishedAt;
    private Integer lastExitCode;
    private final Deque<String> recentLogs = new ArrayDeque<>(MAX_LOG_LINES);

    public LoadTestRunnerService(
            @Value("${spring.datasource.username:root}") String dbUser,
            @Value("${spring.datasource.password:}") String dbPassword,
            @Value("${spring.datasource.url:jdbc:mysql://localhost:3306/Rapid_Dispatch_System}") String dbUrl,
            @Value("${server.port:8080}") int serverPort
    ) {
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
        this.dbName = extractDbName(dbUrl);
        this.serverPort = serverPort;
    }

    public AdminDtos.ScriptRunStatus startScript(String rawTier) {
        if (rawTier == null || rawTier.isBlank()) {
            throw new BadRequestException("tier is required (SMOKE, BASELINE, STRESS, SPIKE).");
        }
        String tier = rawTier.trim().toUpperCase(Locale.ROOT);
        String scriptRelPath = ALLOWED_SCRIPTS.get(tier);
        if (scriptRelPath == null) {
            throw new BadRequestException("Unsupported tier '" + rawTier + "'. Allowed: SMOKE, BASELINE, STRESS, SPIKE.");
        }

        Path projectDir = Path.of("").toAbsolutePath();
        Path scriptPath = projectDir.resolve(scriptRelPath);
        if (!Files.exists(scriptPath)) {
            throw new BadRequestException("Load test script not found at: " + scriptRelPath);
        }

        String bashExecutable = resolveBashExecutable();

        synchronized (lock) {
            if (currentProcess != null && currentProcess.isAlive()) {
                throw new ConflictException("A load test (" + currentTier + ") is already running. Stop it first.");
            }

            recentLogs.clear();
            currentTier = tier;
            startedAt = Instant.now();
            finishedAt = null;
            lastExitCode = null;

            ProcessBuilder pb = new ProcessBuilder(bashExecutable, scriptRelPath);
            pb.directory(projectDir.toFile());
            pb.redirectErrorStream(true);

            Map<String, String> env = pb.environment();
            env.put("DB_USER", dbUser);
            env.put("DB_PASSWORD", dbPassword);
            env.put("DB_NAME", dbName);
            env.put("HOST", "http://localhost:" + serverPort);
            ensureUnixToolsOnPath(env, bashExecutable);

            try {
                Process proc = pb.start();
                currentProcess = proc;
                appendLog("[runner] Started " + tier + " (" + scriptRelPath + ") PID=" + proc.pid());
                startLogReader(proc, tier);
                return snapshotLocked();
            } catch (IOException ex) {
                finishedAt = Instant.now();
                lastExitCode = -1;
                appendLog("[runner] Failed to start " + tier + ": " + ex.getMessage());
                throw new BadRequestException("Failed to launch bash script: " + ex.getMessage());
            }
        }
    }

    public AdminDtos.ScriptRunStatus getStatus() {
        synchronized (lock) {
            return snapshotLocked();
        }
    }

    public AdminDtos.ScriptRunStatus stopCurrent() {
        synchronized (lock) {
            if (currentProcess != null) {
                long pid = currentProcess.pid();
                appendLog("[runner] Stopping " + currentTier + " (PID=" + pid + ") and all load-test worker processes...");
                terminateProcessTree(currentProcess);
            }
            // Also sweep any reparented MSYS2/Windows Locust worker processes for this project
            terminateOrphanedLoadWorkers();
            if (finishedAt == null && startedAt != null) {
                finishedAt = Instant.now();
            }
            if (lastExitCode == null && startedAt != null) {
                lastExitCode = -1;
            }
            return snapshotLocked();
        }
    }

    private void terminateProcessTree(Process process) {
        long pid = process.pid();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            try {
                new ProcessBuilder("taskkill", "/F", "/T", "/PID", Long.toString(pid))
                        .redirectErrorStream(true)
                        .start()
                        .waitFor();
            } catch (Exception ex) {
                log.warn("taskkill failed for PID={}: {}", pid, ex.getMessage());
            }
        }
        try {
            process.toHandle().descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        } catch (Exception ex) {
            log.warn("Error stopping process PID={}: {}", pid, ex.getMessage());
        }
    }

    private void terminateOrphanedLoadWorkers() {
        ProcessHandle.allProcesses().forEach(ph -> {
            String cmd = ph.info().commandLine().orElse("");
            if (cmd.contains("operator_load.py")
                    || cmd.contains("citizen_load.py")
                    || cmd.contains("run_tier.sh")) {
                try {
                    ph.descendants().forEach(ProcessHandle::destroyForcibly);
                    ph.destroyForcibly();
                } catch (Exception ex) {
                    log.debug("Could not terminate worker PID={}: {}", ph.pid(), ex.getMessage());
                }
            }
        });
    }

    @PreDestroy
    public void cleanupOnShutdown() {
        stopCurrent();
    }

    private void startLogReader(Process proc, String tier) {
        Thread reader = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String trimmed = line.stripTrailing();
                    if (!trimmed.isEmpty()) {
                        synchronized (lock) {
                            appendLog(trimmed);
                        }
                    }
                }
            } catch (IOException ex) {
                log.debug("Log stream closed for tier {}: {}", tier, ex.getMessage());
            } finally {
                int code = -1;
                try {
                    code = proc.waitFor();
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
                synchronized (lock) {
                    if (currentProcess == proc) {
                        lastExitCode = code;
                        finishedAt = Instant.now();
                        appendLog("[runner] " + tier + " exited with code " + code);
                    }
                }
            }
        }, "load-test-runner-" + tier.toLowerCase(Locale.ROOT));
        reader.setDaemon(true);
        reader.start();
    }

    private void appendLog(String line) {
        if (recentLogs.size() >= MAX_LOG_LINES) {
            recentLogs.removeFirst();
        }
        recentLogs.addLast(line);
    }

    private AdminDtos.ScriptRunStatus snapshotLocked() {
        boolean running = currentProcess != null && currentProcess.isAlive();
        Long pid = currentProcess != null ? currentProcess.pid() : null;
        return new AdminDtos.ScriptRunStatus(
                running,
                currentTier,
                pid,
                startedAt != null ? startedAt.toString() : null,
                finishedAt != null ? finishedAt.toString() : null,
                lastExitCode,
                new ArrayList<>(recentLogs)
        );
    }

    private static void ensureUnixToolsOnPath(Map<String, String> env, String bashExecutable) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win")) {
            return;
        }
        Path bashPath = Path.of(bashExecutable);
        Path usrBin = bashPath.getParent();
        if (usrBin == null || !Files.isDirectory(usrBin)) {
            return;
        }
        StringBuilder prefix = new StringBuilder(usrBin.toString());
        Path gitRoot = usrBin.getParent() != null ? usrBin.getParent().getParent() : null;
        if (gitRoot != null) {
            Path mingwBin = gitRoot.resolve("mingw64").resolve("bin");
            if (Files.isDirectory(mingwBin)) {
                prefix.append(";").append(mingwBin);
            }
        }
        String pathKey = env.containsKey("Path") ? "Path" : "PATH";
        String existing = env.getOrDefault(pathKey, "");
        env.put(pathKey, prefix + (existing.isEmpty() ? "" : ";" + existing));
    }

    private static String resolveBashExecutable() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            // Prefer usr\bin\bash.exe directly (avoids bin\bash.exe launcher stub reparenting children)
            List<String> candidates = List.of(
                    "C:\\Program Files\\Git\\usr\\bin\\bash.exe",
                    "C:\\Program Files\\Git\\bin\\bash.exe",
                    "C:\\Program Files (x86)\\Git\\usr\\bin\\bash.exe",
                    "C:\\Program Files (x86)\\Git\\bin\\bash.exe"
            );
            for (String candidate : candidates) {
                if (Files.isExecutable(Path.of(candidate))) {
                    return candidate;
                }
            }
        }
        return "bash";
    }

    private static String extractDbName(String jdbcUrl) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            return "Rapid_Dispatch_System";
        }
        String withoutQuery = jdbcUrl.contains("?") ? jdbcUrl.substring(0, jdbcUrl.indexOf('?')) : jdbcUrl;
        int lastSlash = withoutQuery.lastIndexOf('/');
        if (lastSlash >= 0 && lastSlash + 1 < withoutQuery.length()) {
            return withoutQuery.substring(lastSlash + 1);
        }
        return "Rapid_Dispatch_System";
    }
}
