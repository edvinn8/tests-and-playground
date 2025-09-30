import { getRandomDelay } from './utils';
describe('Utils - Helpers', () => {
  describe('getRandomDelay', () => {
    it('should return a number between min and max inclusive', () => {
      const min = 1;
      const max = 10;
      const result = getRandomDelay(min, max);
      expect(result).toBeGreaterThanOrEqual(min);
      expect(result).toBeLessThanOrEqual(max);
    });

    it('should return min when min and max are the same', () => {
      const min = 5;
      const max = 5;
      const result = getRandomDelay(min, max);
      expect(result).toBe(min);
    });

    it('should handle zero as a boundary', () => {
      const min = 0;
      const max = 5;
      const result = getRandomDelay(min, max);
      expect(result).toBeGreaterThanOrEqual(min);
      expect(result).toBeLessThanOrEqual(max);
    });

    it('should handle large ranges', () => {
      const min = 1;
      const max = 1000000;
      const result = getRandomDelay(min, max);
      expect(result).toBeGreaterThanOrEqual(min);
      expect(result).toBeLessThanOrEqual(max);
    });
  });
});
