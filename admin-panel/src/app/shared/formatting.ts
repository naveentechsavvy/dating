/** Human labels for API enum values (e.g. PENDING_VERIFICATION → "Pending verification"). */
export function label(value: string | null | undefined): string {
  if (!value) {
    return '';
  }
  const text = value.toLowerCase().replace(/_/g, ' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** Minor currency units to a display price, e.g. 49900 INR → "₹499". */
export function price(minor: number, currency: string): string {
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency, maximumFractionDigits: 2 }).format(minor / 100);
}

/** CSS modifier for a status badge. */
export function tone(status: string): 'success' | 'error' | 'warning' | 'neutral' {
  switch (status) {
    case 'ACTIVE':
    case 'APPROVED':
    case 'RESOLVED':
      return 'success';
    case 'BANNED':
    case 'SUSPENDED':
    case 'REJECTED':
      return 'error';
    case 'OPEN':
    case 'PENDING':
    case 'IN_REVIEW':
    case 'PENDING_VERIFICATION':
      return 'warning';
    default:
      return 'neutral';
  }
}
