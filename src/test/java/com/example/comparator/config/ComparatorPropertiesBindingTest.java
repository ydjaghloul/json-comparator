package com.example.comparator.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import com.example.comparator.config.ComparatorProperties.ArrayOrder;
import com.example.comparator.config.ComparatorProperties.Comparison;
import com.example.comparator.model.NullMatching;
import com.example.comparator.model.TypeMatching;

/** The {@code comparison.*} section of the configuration must really be read (it was silently ignored once). */
class ComparatorPropertiesBindingTest {

    private static Comparison bind(Map<String, Object> properties) {
        return new Binder(new MapConfigurationPropertySource(properties)).bind("comparison", Comparison.class)
                .orElse(null);
    }

    @Test
    void everySettingOfTheComparisonSectionIsBound() {
        Comparison comparison = bind(Map.of(
                "comparison.type-matching", "LENIENT",
                "comparison.null-matching", "LENIENT",
                "comparison.array-order", "ORDERED",
                "comparison.ignore-duplicates", "true",
                "comparison.ignore-paths[0]", "$.generatedAt",
                "comparison.id-properties[0]", "ref",
                "comparison.unordered-arrays[0].path", "$.items",
                "comparison.unordered-arrays[0].key", "sku"));

        assertThat(comparison).isNotNull();
        assertThat(comparison.typeMatching()).isEqualTo(TypeMatching.LENIENT);
        assertThat(comparison.nullMatching()).isEqualTo(NullMatching.LENIENT);
        assertThat(comparison.arrayOrder()).isEqualTo(ArrayOrder.ORDERED);
        assertThat(comparison.ignoreDuplicates()).isTrue();
        assertThat(comparison.ignorePaths()).containsExactly("$.generatedAt");
        assertThat(comparison.idProperties()).containsExactly("ref");
        assertThat(comparison.unorderedArrays()).singleElement().satisfies(rule -> {
            assertThat(rule.path()).isEqualTo("$.items");
            assertThat(rule.key()).isEqualTo("sku");
        });
    }

    @Test
    void unsetSettingsKeepTheirDefaults() {
        Comparison comparison = bind(Map.of("comparison.null-matching", "LENIENT"));

        assertThat(comparison.nullMatching()).isEqualTo(NullMatching.LENIENT);
        assertThat(comparison.typeMatching()).isEqualTo(TypeMatching.STRICT);
        assertThat(comparison.arrayOrder()).isEqualTo(ArrayOrder.UNORDERED);
        assertThat(comparison.ignoreDuplicates()).isFalse();
        assertThat(comparison.idProperties()).contains("id", "code");
    }
}
