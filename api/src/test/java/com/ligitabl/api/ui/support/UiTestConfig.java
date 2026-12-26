package com.ligitabl.api.ui.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import com.ligitabl.api.ui.testdata.A;
import com.ligitabl.api.ui.testdata.Lookup;
import com.ligitabl.api.ui.testdata.PredictionBuilder;
import com.ligitabl.api.ui.testdata.RoundBuilder;
import com.ligitabl.api.ui.testdata.RoundResultBuilder;
import com.ligitabl.api.ui.testdata.SeasonBuilder;
import com.ligitabl.api.ui.testdata.SeasonProgress;
import com.ligitabl.api.ui.testdata.Teams;
import com.ligitabl.api.ui.testdata.UserBuilder;

/** Imported rather than {@code @Component}: the app's component scan would add them to every Spring test. */
@TestConfiguration
@Import({
    A.class,
    Lookup.class,
    SeasonProgress.class,
    Teams.class,
    SeasonBuilder.class,
    RoundBuilder.class,
    UserBuilder.class,
    PredictionBuilder.class,
    RoundResultBuilder.class
})
public class UiTestConfig {

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }
}
