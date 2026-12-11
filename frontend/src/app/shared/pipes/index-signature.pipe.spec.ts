import { describe, expect, it } from 'vitest';
import { IndexSignaturePipe } from './index-signature.pipe';

describe('IndexSignaturePipe', () => {
  const pipe = new IndexSignaturePipe();

  it('formats simple, INCLUDE and partial index requests clearly', () => {
    expect(
      pipe.transform({
        table: 'orders',
        keyColumns: ['customer_id'],
        includeColumns: ['status', 'total_amount'],
        method: 'BTREE',
      })
    ).toBe('orders(customer_id) INCLUDE(status,total_amount)');

    expect(
      pipe.transform({
        table: 'orders',
        keyColumns: ['created_at:desc'],
        partialColumn: 'status',
        partialValue: 'PENDING',
        method: 'BTREE',
      })
    ).toBe("orders(created_at:desc) WHERE status='PENDING'");

    expect(pipe.transform(null)).toBe('');
  });
});
