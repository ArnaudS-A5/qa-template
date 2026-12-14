package com.example.qa.reporting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.apache.commons.csv.CSVFormat;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.slf4j.LoggerFactory;

/** Correspondances chargées une fois par listener. La cible reste opaque pour le socle. */
final class ReportingMapping {
    private ReportingMapping() {}

    static Function<MethodSource, Optional<String>> fromFile(Path path) {
        Map<String, String> targets = new HashMap<>();
        var format = CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).build();
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8);
             var csv = format.parse(reader)) {
            if (!csv.getHeaderNames().equals(List.of("test", "target"))) {
                throw new IllegalArgumentException("En-têtes de mapping invalides");
            }
            for (var row : csv) {
                if (row.size() != 2 || row.get(0).isBlank() || row.get(1).isBlank()
                        || targets.putIfAbsent(row.get(0).strip(), row.get(1).strip()) != null) {
                    throw new IllegalArgumentException("Correspondance invalide ou dupliquée");
                }
            }
        } catch (IOException | RuntimeException error) {
            LoggerFactory.getLogger("qa").warn("Reporting désactivé : mapping illisible ou invalide ({})",
                    error.getClass().getSimpleName());
            return source -> Optional.empty();
        }
        var immutable = Map.copyOf(targets);
        return source -> Optional.ofNullable(immutable.get(source.getClassName() + "#"
                + source.getMethodName() + "(" + source.getMethodParameterTypes().replace(" ", "") + ")"));
    }
}
