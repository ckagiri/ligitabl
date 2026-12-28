package com.ligitabl.app.usecase.contest.getprofilecontestlists;

import java.util.UUID;

public record GetProfileContestListsQuery(UUID userId, int activePage, int pastPage) {}
