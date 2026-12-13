import { request } from './client.ts';
import type { Order, Product, QueueStatus, Reconciliation, Sale, Session, Stats } from './types.ts';

interface Credentials {
  email: string;
  password: string;
}

export interface NewProduct {
  name: string;
  description: string | null;
  imageUrl: string | null;
  pricePaise: number;
}

export interface NewSale {
  productId: string;
  totalStock: number;
  perUserLimit: number;
  startsAt: string;
  endsAt: string;
}

export const api = {
  login: (body: Credentials) => request<Session>('/auth/login', { method: 'POST', body }),
  register: (body: Credentials) => request<Session>('/auth/register', { method: 'POST', body }),

  sales: () => request<Sale[]>('/sales'),
  sale: (id: string) => request<Sale>(`/sales/${id}`),

  joinQueue: (saleId: string) => request<QueueStatus>(`/sales/${saleId}/queue`, { method: 'POST' }),
  queueStatus: (saleId: string) => request<QueueStatus>(`/sales/${saleId}/queue/status`),
  purchase: (saleId: string, idempotencyKey: string) =>
    request<{ reservationId: string }>(`/sales/${saleId}/purchase`, { method: 'POST', idempotencyKey }),

  orders: () => request<Order[]>('/orders/me'),
  order: (id: string) => request<Order>(`/orders/${id}`),
  pay: (orderId: string, idempotencyKey: string) =>
    request<{ orderStatus: string }>(`/orders/${orderId}/pay`, { method: 'POST', idempotencyKey }),

  createProduct: (body: NewProduct) => request<Product>('/admin/products', { method: 'POST', body }),
  createSale: (body: NewSale) => request<Sale>('/admin/sales', { method: 'POST', body }),
  resetSale: (saleId: string) => request<Sale>(`/admin/sales/${saleId}/reset`, { method: 'POST' }),
  stats: () => request<Stats>('/admin/stats'),
  reconciliation: () => request<Reconciliation>('/admin/reconciliation'),
};
