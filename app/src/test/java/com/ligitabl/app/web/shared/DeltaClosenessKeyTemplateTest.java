package com.ligitabl.app.web.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import com.ligitabl.model.domain.prediction.HitDistribution;

class DeltaClosenessKeyTemplateTest {

    private SpringTemplateEngine engine;

    @BeforeEach
    void setup() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
    }

    @Test
    void countsEachBand_withCloseCallsAndNearMissesTogether() {
        assertThat(keyText(new HitDistribution(5, 4, 5, 6))).isEqualTo("Exact (5) Within 3 (9) 4+ off (6)");
    }

    @Test
    void showsZeroForAnEmptyBand() {
        assertThat(keyText(new HitDistribution(0, 0, 0, 20))).isEqualTo("Exact (0) Within 3 (0) 4+ off (20)");
    }

    @Test
    void showsLabelsOnly_withoutADistribution() {
        assertThat(keyText(null)).isEqualTo("Exact Within 3 4+ off");
    }

    private String keyText(HitDistribution distribution) {
        Context context = new Context();
        if (distribution != null) {
            context.setVariable("distribution", distribution);
        }
        return engine.process("fragments/delta-closeness-key", Set.of("key"), context)
                .replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
