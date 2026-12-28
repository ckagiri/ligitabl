package com.ligitabl.app.usecase.matchadmin.getmatchadmindetails;

public record GetMatchAdminDetailsQuery(String competitionIdentifier, Integer roundPosition, String matchSlug) {}
