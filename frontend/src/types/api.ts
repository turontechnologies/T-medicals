/**
 * Shapes shared with the backend.
 * Mirrors backend `common.api.ApiResponse` and `common.api.PageResponse`.
 */
export interface ApiResponse<T> {
  success: boolean;
  message?: string;
  data: T;
  timestamp: string;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface PageParams {
  page?: number;
  size?: number;
  sort?: string;
}

/** Field → message map returned on 400 validation errors. */
export type ValidationErrors = Record<string, string>;
