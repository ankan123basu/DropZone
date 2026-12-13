// Mirrors the backend's response records.

export type SaleStatus = 'SCHEDULED' | 'LIVE' | 'ENDED';
export type OrderStatus = 'PENDING_PAYMENT' | 'PAID' | 'EXPIRED' | 'CANCELLED';

export interface Product {
  id: string;
  name: string;
  description: string | null;
  imageUrl: string | null;
  pricePaise: number;
}

export interface Sale {
  id: string;
  product: Product;
  totalStock: number;
  perUserLimit: number;
  startsAt: string;
  endsAt: string;
  status: SaleStatus;
}

export interface Session {
  accessToken: string;
  expiresInSeconds: number;
  userId: string;
  role: 'USER' | 'ADMIN';
}

export interface QueueStatus {
  state: 'NOT_QUEUED' | 'WAITING' | 'ADMITTED';
  position: number | null;
  admittedUntil: string | null;
  soldOut: boolean;
}

export interface Order {
  id: string;
  reservationId: string;
  saleId: string;
  productName: string;
  quantity: number;
  amountPaise: number;
  status: OrderStatus;
  createdAt: string;
  payBefore: string | null;
}

export interface StockUpdate {
  stock: number | null;
  status: SaleStatus;
}

export interface SaleStats {
  saleId: string;
  productName: string;
  status: SaleStatus;
  startsAt: string;
  endsAt: string;
  totalStock: number;
  stock: number | null;
  reserved: number | null;
  inFlight: number;
  waiting: number;
  admitted: number;
  orders: Partial<Record<OrderStatus, number>>;
}

export interface SaleCheck {
  saleId: string;
  productName: string;
  totalStock: number;
  stock: number | null;
  inFlight: number;
  activeOrders: number;
  /** Units found minus totalStock */
  difference: number;
  result: 'BALANCED' | 'MISSING_UNITS' | 'OVERSOLD' | 'NOT_IN_REDIS';
}

export interface Reconciliation {
  checkedAt: string;
  balanced: boolean;
  sales: SaleCheck[];
}

export interface Stats {
  at: string;
  outboxPending: number;
  sales: SaleStats[];
}
