package com.ligitabl.app.ui.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import com.ligitabl.app.ui.testdata.A;
import com.ligitabl.app.ui.testdata.ContestBuilder;
import com.ligitabl.app.ui.testdata.Lookup;
import com.ligitabl.app.ui.testdata.PredictionBuilder;
import com.ligitabl.app.ui.testdata.RoundBuilder;
import com.ligitabl.app.ui.testdata.RoundResultBuilder;
import com.ligitabl.app.ui.testdata.SeasonBuilder;
import com.ligitabl.app.ui.testdata.SeasonProgress;
import com.ligitabl.app.ui.testdata.Teams;
import com.ligitabl.app.ui.testdata.UserBuilder;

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
    RoundResultBuilder.class,
    ContestBuilder.class
})
public class UiTestConfig {

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }
}
