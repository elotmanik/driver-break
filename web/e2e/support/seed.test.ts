// @vitest-environment node
import { describe, expect, it } from 'vitest';
import { geohash } from './seed';

// Same vectors as the app's GeoTest, so seeded restaurants match what Geo.kt queries.
describe('geohash', () => {
  it('matches Geo.geohashForLocation', () => {
    expect(geohash(57.64911, 10.40744, 11)).toBe('u4pruydqqvj');
    expect(geohash(48.8686, 2.3314)).toBe('u09wj038jx');
  });

  it('puts a coordinate on a cell split in the lower half, like Geo.kt', () => {
    expect(geohash(0, 0)).toBe('7zzzzzzzzz');
  });
});
