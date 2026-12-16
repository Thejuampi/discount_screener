//! Cold quote-enrichment retry policy. The regular refresh still visits the whole universe.

#[derive(Default)]
pub(crate) struct ColdRetryProgress {
    consecutive_stalls: u8,
}

impl ColdRetryProgress {
    pub(crate) fn should_stop(
        &mut self,
        total: usize,
        before: usize,
        after: usize,
        backed_off: bool,
    ) -> bool {
        // Keep the original retry budget for larger outages and provider cooldowns.
        // The retry set is a subset of the attempted batch; an equal count means
        // the same symbols still need enrichment, not just a similar coverage rate.
        if !backed_off && after > 0 && after == before && after <= total / 20 {
            self.consecutive_stalls = self.consecutive_stalls.saturating_add(1);
        } else {
            self.consecutive_stalls = 0;
        }
        self.consecutive_stalls >= 2
    }
}

#[cfg(test)]
mod tests {
    use super::ColdRetryProgress;

    #[test]
    fn russell_trace_stops_after_two_stalled_tail_retries() {
        let mut policy = ColdRetryProgress::default();
        assert!(!policy.should_stop(1937, 1084, 670, false));
        assert!(!policy.should_stop(1937, 670, 71, false));
        assert!(!policy.should_stop(1937, 71, 71, false));
        assert!(policy.should_stop(1937, 71, 71, false));
    }

    #[test]
    fn sp500_single_missing_symbol_stops_but_is_not_complete() {
        let mut policy = ColdRetryProgress::default();
        assert!(!policy.should_stop(500, 1, 1, false));
        assert!(policy.should_stop(500, 1, 1, false));
        assert!(!policy.should_stop(500, 1, 0, false));
    }

    #[test]
    fn throttling_and_progress_both_reset_the_streak() {
        let mut policy = ColdRetryProgress::default();
        assert!(!policy.should_stop(500, 10, 10, false));
        assert!(!policy.should_stop(500, 10, 10, true));
        assert!(!policy.should_stop(500, 10, 10, false));
        assert!(!policy.should_stop(500, 10, 1, false));
        assert!(!policy.should_stop(500, 1, 1, false));
        assert!(policy.should_stop(500, 1, 1, false));
    }

    #[test]
    fn broad_failure_preserves_the_original_retry_budget() {
        let mut policy = ColdRetryProgress::default();
        for _ in 0..6 {
            assert!(!policy.should_stop(500, 26, 26, false));
            assert!(!policy.should_stop(500, 500, 500, false));
        }
        assert!(!policy.should_stop(500, 25, 25, false));
        assert!(policy.should_stop(500, 25, 25, false));
    }
}
