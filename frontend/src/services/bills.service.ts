/**
 * Bills, payments, refunds, transactions and online payments (contract §9).
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type {
  ApiBill,
  ApiTransaction,
  BillFilters,
  BillRow,
  OnlineInit,
  Page,
  PaymentResult,
  Receipt,
  TransactionFilters,
} from "@/types/api-models";
import type { PaymentMethod } from "@/types/domain";

import { clean } from "./platform.service";

export const billsService = {
  list: (f: BillFilters = {}) => api.get<Page<BillRow>>(endpoints.bills.list, { params: clean(f) }),
  export: (f: BillFilters = {}) =>
    api.download(
      endpoints.bills.export,
      clean({ ...f, page: undefined, size: undefined }),
      "bills.csv",
    ),
  detail: (id: string) => api.get<ApiBill>(endpoints.bills.detail(id)),
  pay: (
    id: string,
    body: { amount: number; method: Exclude<PaymentMethod, "Online">; reference?: string },
  ) => api.send<PaymentResult>("POST", endpoints.bills.payments(id), body),
  requestRefund: (id: string, amount: number, reason: string) =>
    api.send<ApiBill>("POST", endpoints.bills.refund(id), { amount, reason }),
  decideRefund: (id: string, approve: boolean, note?: string) =>
    api.send<{ bill: ApiBill; transaction?: ApiTransaction }>(
      "POST",
      endpoints.bills.refundDecision(id),
      { approve, note },
    ),
  cancel: (id: string, reason: string) =>
    api.send<ApiBill>("POST", endpoints.bills.cancel(id), { reason }),

  transactions: (f: TransactionFilters = {}) =>
    api.get<Page<ApiTransaction>>(endpoints.transactions.list, { params: clean(f) }),
  exportTransactions: (f: TransactionFilters = {}) =>
    api.download(
      endpoints.transactions.export,
      clean({ ...f, page: undefined, size: undefined }),
      "transactions.csv",
    ),
  receipt: (txId: string) => api.get<Receipt>(endpoints.transactions.receipt(txId)),

  initOnline: (billId: string, amount: number, email?: string) =>
    api.post<OnlineInit>(endpoints.onlinePayments.initialize, { billId, amount, email }),
  /** 200 = recorded; 202 = still pending (poll); errors throw (402 failed). */
  verifyOnline: (reference: string) =>
    api.send<PaymentResult | { status: "Pending" }>("POST", endpoints.onlinePayments.verify, {
      reference,
    }),
};
