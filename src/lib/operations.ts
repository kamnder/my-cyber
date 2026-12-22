export type SessionMode = "open" | "timed";
export type SessionStatus = "active" | "completed" | "cancelled";
export type LedgerKind = "session_income" | "drink_sale" | "customer_charge" | "customer_payment" | "expense" | "deposit" | "withdrawal" | "adjustment";

export type SessionRecord = {
  id: string;
  shopId: string;
  deviceId: string;
  deviceName: string;
  customerId?: string | null;
  customerName?: string | null;
  mode: SessionMode;
  status: SessionStatus;
  hourlyRatePiasters: number;
  startedAt: number;
  plannedMinutes: number | null;
  endedAt?: number | null;
  amountPiasters?: number;
};

export type LedgerRecord = {
  id: string;
  shopId: string;
  kind: LedgerKind;
  amountPiasters: number;
  customerId?: string | null;
  customerName?: string | null;
  sessionId?: string | null;
  note?: string;
  occurredAt: number;
  createdBy: string;
};

export function calculateSessionAmount(session: Pick<SessionRecord, "hourlyRatePiasters" | "startedAt" | "plannedMinutes" | "mode">, now = Date.now()) {
  const elapsedMs = Math.max(0, now - session.startedAt);
  const billableMs = session.mode === "timed" && session.plannedMinutes != null
    ? Math.min(elapsedMs, session.plannedMinutes * 60_000)
    : elapsedMs;
  // Bill by started minute, with a minimum of one minute.
  const minutes = Math.max(1, Math.ceil(billableMs / 60_000));
  return Math.round(session.hourlyRatePiasters * minutes / 60);
}

export function getSessionRemainingMs(session: Pick<SessionRecord, "mode" | "startedAt" | "plannedMinutes">, now = Date.now()) {
  if (session.mode !== "timed" || !session.plannedMinutes) return null;
  return Math.max(0, session.startedAt + session.plannedMinutes * 60_000 - now);
}

export function formatDuration(ms: number) {
  const totalSeconds = Math.max(0, Math.floor(ms / 1000));
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  return [hours, minutes, seconds].map(value => String(value).padStart(2, "0")).join(":");
}

export function summarizeLedger(records: LedgerRecord[]) {
  return records.reduce((summary, record) => {
    const amount = Math.max(0, Math.round(record.amountPiasters || 0));
    if (record.kind === "session_income") {
      summary.sessionIncome += amount;
      summary.cashSessionIncome += amount;
    } else if (record.kind === "drink_sale") summary.drinkIncome += amount;\n    else if (record.kind === "customer_charge") summary.sessionIncome += amount;
    else if (record.kind === "customer_payment") summary.customerPayments += amount;
    else if (record.kind === "expense") summary.expenses += amount;
    else if (record.kind === "deposit") summary.deposits += amount;
    else if (record.kind === "withdrawal") summary.withdrawals += amount;
    else summary.adjustments += amount;
    return summary;
  }, { sessionIncome: 0, drinkIncome: 0, cashSessionIncome: 0, customerPayments: 0, expenses: 0, deposits: 0, withdrawals: 0, adjustments: 0 });
}

export function retainRecentTransactions<T extends { occurredAt: number }>(records: T[], now = Date.now()) {
  const cutoff = now - 90 * 24 * 60 * 60 * 1000;
  return records.filter(record => record.occurredAt >= cutoff).sort((a, b) => b.occurredAt - a.occurredAt);
}

export function formatEgp(piasters: number) {
  return new Intl.NumberFormat("ar-EG", { style: "currency", currency: "EGP", maximumFractionDigits: 2 }).format(piasters / 100);
}
