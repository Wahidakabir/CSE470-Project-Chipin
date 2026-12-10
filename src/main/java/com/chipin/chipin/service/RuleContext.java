package com.chipin.chipin.service;

import com.chipin.chipin.model.RecordType;

import java.time.LocalDateTime;

// What a rule is asked to check: which saved record, in which group, and the current time.
public record RuleContext(RecordType recordType, Long recordId, String groupId, LocalDateTime now) {}