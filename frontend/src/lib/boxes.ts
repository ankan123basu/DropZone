// How a sale's stock is drawn as boxes on a shelf.

const MAX_BOXES = 200;

/**
 * The colour of a drop's page and boxes, and which version of the 3D shoe stands out against it. The demo shoes have
 * their own; every other name always gets the same one.
 */
const LOOKS = [
  { color: '#ff7a33', shoe: 'street' },
  { color: '#ffd02e', shoe: 'midnight' },
  { color: '#6cc5ff', shoe: 'beach' },
  { color: '#ff9bbd', shoe: 'midnight' },
] as const;
const NAMED: [string, number][] = [['ember', 0], ['volt', 1], ['glacier', 2]];

export type ShoeVersion = (typeof LOOKS)[number]['shoe'];

export function dropLook(productName: string): { color: string; shoe: ShoeVersion } {
  const name = productName.toLowerCase();
  const index = NAMED.find(([word]) => name.includes(word))?.[1]
    ?? [...name].reduce((hash, char) => (hash * 31 + char.codePointAt(0)!) >>> 0, 7) % LOOKS.length;
  return LOOKS[index]!;
}

export interface ShelfPlan {
  boxes: number;
  pairsPerBox: number;
  columns: number;
}

export function planShelf(totalStock: number, wide = false): ShelfPlan {
  const pairsPerBox = Math.ceil(totalStock / MAX_BOXES);
  const boxes = Math.ceil(totalStock / pairsPerBox);
  return { boxes, pairsPerBox, columns: wide ? 25 : boxes > 50 ? 20 : 10 };
}

/**
 * The order in which boxes leave the shelf: scattered, but the same for every viewer and every render.
 * Returns the rank of each box. A box is gone once its rank is at least the number of boxes left.
 */
export function leavingOrder(boxes: number): number[] {
  const ranks = Array.from({ length: boxes }, (_, i) => i);
  let seed = 42;
  for (let i = boxes - 1; i > 0; i--) {
    seed = (seed * 1_103_515_245 + 12_345) % 2_147_483_648;
    const j = seed % (i + 1);
    [ranks[i], ranks[j]] = [ranks[j]!, ranks[i]!];
  }
  return ranks;
}

/** Rounds up, so that the shelf is empty only when the drop is really sold out. */
export function boxesLeft(stock: number, { pairsPerBox }: ShelfPlan): number {
  return Math.ceil(stock / pairsPerBox);
}
