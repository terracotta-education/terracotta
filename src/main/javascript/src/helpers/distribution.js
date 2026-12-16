/**
 * Whether an experiment skips the participation Distribution step. A single condition experiment
 * has nothing to distribute, and an "All conditions" (within subject) experiment gives every
 * student every condition, so both always use an even distribution.
 */
export function skipsDistribution(experiment) {
  return (experiment?.conditions || []).length === 1 || experiment?.exposureType === "WITHIN";
}
