package com.ligitabl.api.ui.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ligitabl.api.testsupport.AbstractPostgresIT;
import com.ligitabl.api.testsupport.PostgresTestDbCleaner;
import com.ligitabl.api.ui.pages.App;
import com.ligitabl.api.ui.testdata.A;
import com.ligitabl.api.ui.testdata.Lookup;
import com.ligitabl.api.ui.testdata.SeasonProgress;
import com.microsoft.playwright.Page;

/**
 * Base for browser tests: an empty database, the clock at mid-season and a fresh browser each time.
 * Never {@code @Transactional}: the app reads on its own connections and would not see the data.
 */
@UiTest
public abstract class AbstractUiIT extends AbstractPostgresIT {

    @Autowired
    protected A a;

    @Autowired
    protected Lookup the;

    @Autowired
    protected SeasonProgress seasonProgress;

    @Autowired
    protected MutableClock clock;

    @Autowired
    private JdbcTemplate jdbc;

    protected App app;

    @BeforeEach
    void startClean(Page page) {
        PostgresTestDbCleaner.truncateAllDomainTables(jdbc);
        clock.reset();
        app = new App(page);
    }
}
