package com.ligitabl.app.ui.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ligitabl.app.testsupport.AbstractPostgresIT;
import com.ligitabl.app.testsupport.PostgresTestDbCleaner;
import com.ligitabl.app.ui.pages.App;
import com.ligitabl.app.ui.testdata.A;
import com.ligitabl.app.ui.testdata.Lookup;
import com.ligitabl.app.ui.testdata.SeasonProgress;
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
