export function formatInrFromMinor(amountMinor: number, type: string): string {
  const sign: string = type === "CREDIT" ? "+" : type === "DEBIT" ? "−" : "";
  const major: number = Math.abs(amountMinor) / 100;
  return `${sign}₹${major.toLocaleString("en-IN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

export function formatInrMajor(amountMinor: number): string {
  const major: number = Math.abs(amountMinor) / 100;
  return `₹${major.toLocaleString("en-IN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

export function formatOccurredAt(epochMs: number): string {
  return new Date(epochMs).toLocaleString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function formatDateOnly(epochMs: number): string {
  return new Date(epochMs).toLocaleDateString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
  });
}
