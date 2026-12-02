package uacrf.authz

# Production UACRF baseline safety policy (OPA 1.0 Rego v1).
# Default decision is always fail-closed DENY unless explicit requirements hold.

policy_version := "baseline-1.0.0"

effective_max_blast_radius := min([input.policy.maxBlastRadius, input.policy.sectorMaxBlastRadius]) if {
  is_number(input.policy.sectorMaxBlastRadius)
  input.policy.sectorMaxBlastRadius > 0
} else := input.policy.maxBlastRadius

has_irreversibility_or_blast_breach if {
  input.action.reversible != true
}

has_irreversibility_or_blast_breach if {
  input.action.blastRadius > effective_max_blast_radius
}

needs_distinct_approval if {
  input.environment == "production"
}

needs_distinct_approval if {
  input.graphReconciliationStatus != "COMPLETE"
}

needs_distinct_approval if {
  input.runbook.certified != true
}

needs_distinct_approval if {
  input.policy.requireDistinctApproval == true
}

default decision := {
  "outcome": "DENY",
  "reasons": ["DEFAULT_FAIL_CLOSED"],
  "policyVersion": "baseline-1.0.0"
}

decision := {
  "outcome": "DENY",
  "reasons": ["BLAST_RADIUS_OR_IRREVERSIBILITY_EXCEEDED"],
  "policyVersion": policy_version
} if {
  has_irreversibility_or_blast_breach
}

decision := {
  "outcome": "RECOMMEND",
  "reasons": ["EVIDENCE_PROVISIONAL_OR_UNKNOWN"],
  "policyVersion": policy_version
} if {
  not has_irreversibility_or_blast_breach
  input.evidenceQualification != "QUALIFIED"
}

decision := {
  "outcome": "APPROVAL_REQUIRED",
  "reasons": ["PRODUCTION_OR_CRITICAL_REQUIRES_DISTINCT_APPROVAL"],
  "policyVersion": policy_version
} if {
  not has_irreversibility_or_blast_breach
  input.evidenceQualification == "QUALIFIED"
  needs_distinct_approval
}

decision := {
  "outcome": "PREAUTHORIZED",
  "reasons": ["NONPROD_REVERSIBLE_CERTIFIED_PATTERN"],
  "policyVersion": policy_version
} if {
  not has_irreversibility_or_blast_breach
  input.evidenceQualification == "QUALIFIED"
  not needs_distinct_approval
}
