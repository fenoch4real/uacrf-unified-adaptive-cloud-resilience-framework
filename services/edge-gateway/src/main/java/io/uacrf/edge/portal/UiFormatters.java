package io.uacrf.edge.portal;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.Locale;
import java.util.Map;

/**
 * Presentation helpers for converting backend enums and policy tokens into human-friendly UI labels.
 * Exposed via @ControllerAdvice @ModelAttribute("ui") so both full app and @WebMvcTest slices bind cleanly.
 */
@ControllerAdvice
public class UiFormatters {

    @ModelAttribute("ui")
    public UiFormatters ui() {
        return this;
    }

    private static final Map<String, String> EXACT_LABELS = Map.ofEntries(
            Map.entry("DRAFT_REVIEW_REQUIRED", "Draft Review Required"),
            Map.entry("PROPOSED_AWAITING_HUMAN", "Proposed · Awaiting Human"),
            Map.entry("HUMAN_CONFIRMED_VERIFIED", "Verified by Operator"),
            Map.entry("HUMAN_CONFIRMED_DEGRADED", "Confirmed · Degraded"),
            Map.entry("HUMAN_ROLLED_BACK", "Rolled Back Manually"),
            Map.entry("COMPENSATED_AUTO", "Auto-Rolled Back"),
            Map.entry("LIVE_EXECUTED", "Live Executed"),
            Map.entry("DRY_RUN_SIMULATED", "Dry-Run Simulated"),
            Map.entry("LIVE_MUTATION_ENABLED", "Live Mutations Enabled"),
            Map.entry("VERIFIED_READ_ONLY", "Verified (Read-Only)"),
            Map.entry("READ_ONLY", "Read-Only"),
            Map.entry("SAMPLE_LOCAL", "Sample Fixture"),
            Map.entry("LIVE_ADAPTER", "Live Connector"),
            Map.entry("ON_DEMAND_ONLY", "On-Demand Only"),
            Map.entry("CONTINUOUS_STREAM", "Continuous Stream"),
            Map.entry("DETERMINISTIC_GROUNDED", "Deterministic Grounded"),
            Map.entry("BLOCKING_CONCERN", "Blocking Concern"),
            Map.entry("NOT_CONFIGURED", "Not Configured"),
            Map.entry("ATTENTION_NEEDED", "Attention Needed"),
            Map.entry("NEEDS_REVIEW", "Needs Review"),
            Map.entry("OVER_QUOTA", "Over Quota"),
            Map.entry("CONDITIONALLY_CERTIFIED", "Conditionally Certified"),
            Map.entry("FINANCIAL_SERVICES", "Financial Services"),
            Map.entry("GENERAL_ENTERPRISE", "General Enterprise"),
            Map.entry("ENERGY_INDUSTRIAL", "Energy & Industrial"),
            Map.entry("GOVERNMENT_INFRA", "Government Infrastructure"),
            Map.entry("HEALTHCARE_CLINICAL", "Healthcare Systems"),
            Map.entry("TELECOMMUNICATIONS", "Telecommunications"),
            Map.entry("APPROVAL_REQUIRED", "Approval Required"),
            Map.entry("BOUNDED_AUTOMATION", "Bounded Automation"),
            Map.entry("EFFECTIVE_ENABLED", "Training Enabled"),
            Map.entry("PENDING_APPROVAL", "Pending Approval"),
            Map.entry("PENDING_REVIEW", "Pending Review"),
            Map.entry("SINGLE_AGENT", "Single Agent"),
            Map.entry("MULTI_AGENT", "Multi-Agent")
    );

    public String label(Object raw) {
        if (raw == null) {
            return "";
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return "";
        }
        String exact = EXACT_LABELS.get(text);
        if (exact != null) {
            return exact;
        }
        if (!text.contains("_") && !text.equals(text.toUpperCase(Locale.ROOT))) {
            return text;
        }
        String[] parts = text.toLowerCase(Locale.ROOT).split("_+");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }
}
