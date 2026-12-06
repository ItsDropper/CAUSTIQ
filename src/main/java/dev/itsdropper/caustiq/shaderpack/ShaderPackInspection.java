package dev.itsdropper.caustiq.shaderpack;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * Bounded, path-safe structural inventory for a discovered shader pack.
 * Shader source contents are never retained or included in the copied report.
 */
public record ShaderPackInspection(
        ShaderPackDescriptor pack,
        List<String> files,
        int metadataOptionCount,
        String metadataFailure
) {
    private static final int MAX_REPORTED_FILES = 200;

    public ShaderPackInspection {
        pack = Objects.requireNonNull(pack, "pack");
        files = List.copyOf(files);
        if (metadataOptionCount < -1) {
            throw new IllegalArgumentException("Metadata option count must be -1 (unavailable) or non-negative");
        }
        metadataFailure = metadataFailure == null || metadataFailure.isBlank()
                ? "" : ShaderPackIssue.sanitizeDisplayText(metadataFailure);
    }

    /**
     * Inspects the pack's shader-relative inventory and option metadata.
     * Metadata failures do not discard an otherwise readable file inventory.
     */
    public static ShaderPackInspection inspect(ShaderPackDescriptor pack) throws IOException {
        Objects.requireNonNull(pack, "pack");
        try (ShaderPackSources sources = ShaderPackSources.open(pack)) {
            List<String> files = sources.listShaderFiles();
            int optionCount = -1;
            String metadataFailure = "";
            try {
                String properties = files.contains("shaders.properties")
                        ? sources.read("shaders.properties") : "";
                optionCount = ShaderPackMetadata.parse(properties, sources, files).options().size();
            } catch (IOException | IllegalArgumentException exception) {
                metadataFailure = ShaderPackIssue.sanitizeDisplayText(exception.getMessage());
            }
            return new ShaderPackInspection(pack, files, optionCount, metadataFailure);
        }
    }

    /** Counts recognized shader stages from filenames only; this is inventory, not compatibility validation. */
    public StageInventory stageInventory() {
        int vertex = 0, fragment = 0, geometry = 0, compute = 0, tessControl = 0, tessEvaluation = 0, glslFiles = 0;
        for (String file : files) {
            int slash = file.lastIndexOf('/');
            int dot = file.lastIndexOf('.');
            if (dot <= slash || dot == file.length() - 1) continue;
            switch (file.substring(dot + 1).toLowerCase(java.util.Locale.ROOT)) {
                case "vsh" -> vertex++;
                case "fsh" -> fragment++;
                case "gsh" -> geometry++;
                case "csh" -> compute++;
                case "tcs" -> tessControl++;
                case "tes" -> tessEvaluation++;
                case "glsl" -> glslFiles++;
                default -> { }
            }
        }
        return new StageInventory(vertex, fragment, geometry, compute, tessControl, tessEvaluation, glslFiles);
    }

    /** Filename-derived stage counts; GLSL files are counted separately from stage entry points. */
    public record StageInventory(int vertex, int fragment, int geometry, int compute,
                                 int tessControl, int tessEvaluation, int glslFiles) {
        public StageInventory {
            if (vertex < 0 || fragment < 0 || geometry < 0 || compute < 0 || tessControl < 0
                    || tessEvaluation < 0 || glslFiles < 0) {
                throw new IllegalArgumentException("Shader stage counts cannot be negative");
            }
        }
        public int entryPointCount() {
            return vertex + fragment + geometry + compute + tessControl + tessEvaluation;
        }
        public String summary() {
            return "VSH=" + vertex + ", FSH=" + fragment + ", GSH=" + geometry
                    + ", CSH=" + compute + ", TCS=" + tessControl + ", TES=" + tessEvaluation
                    + ", GLSL files=" + glslFiles;
        }
    }

    /** Creates a bounded support report containing relative filenames, never absolute paths or shader source. */
    public String createReport() {
        String sourceName = pack.source().getFileName() == null
                ? "unknown" : pack.source().getFileName().toString();
        StringBuilder report = new StringBuilder(1_024);
        report.append("CAUSTIQ Shader Pack Inspection\n")
                .append("Name: ").append(ShaderPackIssue.sanitizeDisplayText(pack.displayName())).append('\n')
                .append("Pack ID: ").append(ShaderPackIssue.sanitizeDisplayText(pack.id())).append('\n')
                .append("Source: ").append(pack.sourceType().name().replace('_', ' '))
                .append(" (").append(ShaderPackIssue.sanitizeDisplayText(sourceName)).append(")\n")
                .append("Layout: ").append(pack.layout().name().replace('_', ' ')).append('\n')
                .append("Shader source files: ").append(pack.shaderFileCount()).append('\n')
                .append("Pipeline entry points: ").append(pack.pipelineEntryPointCount()).append('\n')
                .append("Filename-derived shader stages: ").append(stageInventory().summary()).append('\n')
                .append("Declared uncompressed size: ").append(pack.declaredUncompressedBytes()).append(" bytes\n");
        if (metadataOptionCount >= 0) {
            report.append("Pack options: ").append(metadataOptionCount).append('\n');
        } else {
            report.append("Pack options: unavailable");
            if (!metadataFailure.isBlank()) report.append(" - ").append(metadataFailure);
            report.append('\n');
        }
        report.append("Files under shaders/: ").append(files.size()).append('\n');
        int reported = Math.min(MAX_REPORTED_FILES, files.size());
        for (int index = 0; index < reported; index++) {
            report.append("- shaders/")
                    .append(ShaderPackIssue.sanitizeDisplayText(files.get(index)))
                    .append('\n');
        }
        if (files.size() > reported) {
            report.append("- ... ").append(files.size() - reported)
                    .append(" additional file(s) omitted\n");
        }
        report.append("\nNo absolute game-directory paths or shader source contents are included.");
        return report.toString();
    }

    /**
     * Creates a bounded path-only report for the current inspector search and filter.
     * Only entries from this inspection are accepted; caller-supplied paths are ignored.
     */
    public String createFileListReport(List<String> selectedFiles) {
        Objects.requireNonNull(selectedFiles, "selectedFiles");
        java.util.Set<String> knownFiles = new java.util.HashSet<>(files);
        List<String> matchingFiles = selectedFiles.stream()
                .filter(Objects::nonNull)
                .filter(knownFiles::contains)
                .distinct()
                .toList();

        StringBuilder report = new StringBuilder(512);
        report.append("CAUSTIQ Shader Pack File Paths\n")
                .append("Pack: ").append(ShaderPackIssue.sanitizeDisplayText(pack.displayName())).append('\n')
                .append("Matching files: ").append(matchingFiles.size()).append('\n');
        int reported = Math.min(MAX_REPORTED_FILES, matchingFiles.size());
        for (int index = 0; index < reported; index++) {
            report.append("- ")
                    .append(ShaderPackIssue.sanitizeDisplayText(matchingFiles.get(index)))
                    .append('\n');
        }
        if (matchingFiles.size() > reported) {
            report.append("- ... ").append(matchingFiles.size() - reported)
                    .append(" additional file(s) omitted\n");
        }
        report.append("\nPaths are relative to shaders/. No absolute game-directory paths or shader source contents are included.");
        return report.toString();
    }

}
