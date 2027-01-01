package com.lifepilot.core.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.lifepilot.core.CoreApplication;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.yaml.snakeyaml.Yaml;

/** Every endpoint in the code is in the contract, and the other way round. */
class ContractTest {

    private static final Path CONTRACT = Path.of("../../contracts/openapi/core.yaml");

    @Test
    void controllersMatchTheContract() throws Exception {
        assertThat(operationsInCode()).isEqualTo(operationsInContract());
    }

    private static Set<String> operationsInContract() throws Exception {
        try (Reader reader = Files.newBufferedReader(CONTRACT)) {
            Map<String, Object> contract = new Yaml().load(reader);
            @SuppressWarnings("unchecked")
            var paths = (Map<String, Map<String, Object>>) contract.get("paths");
            return paths.entrySet().stream()
                    .filter(path -> path.getKey().startsWith("/api/"))
                    .flatMap(path ->
                            path.getValue().keySet().stream()
                                    .map(method -> method.toUpperCase() + " " + path.getKey()))
                    .collect(Collectors.toSet());
        }
    }

    private static Set<String> operationsInCode() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        return scanner.findCandidateComponents(CoreApplication.class.getPackageName()).stream()
                .flatMap(bean -> Arrays.stream(load(bean.getBeanClassName()).getDeclaredMethods()))
                .map(method ->
                        AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class))
                .filter(mapping -> mapping != null)
                .flatMap(mapping ->
                        Arrays.stream(mapping.path())
                                .flatMap(path ->
                                        Arrays.stream(mapping.method())
                                                .map(method -> method + " " + path)))
                .collect(Collectors.toSet());
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
