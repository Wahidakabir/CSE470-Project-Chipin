package com.chipin.chipin.service;

import java.util.List;

// The result of a rule that found something. The reason is written for a non-technical admin.
public record AnomalyFinding(String subjectUserId, List<String> involvedUserIds, String reason) {}