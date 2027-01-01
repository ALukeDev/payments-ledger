import { Euler, ExtrudeGeometry, IcosahedronGeometry, LatheGeometry, Matrix4, Path, Quaternion, Shape, ShapeGeometry, Vector2, Vector3 } from 'three';

export type Random = (from?: number, to?: number) => number;
export type Opening = { x: number; spring: number; radius: number };
export type Stone = { x: number; y: number; z: number; width: number; height: number; depth: number; turn: number; tilt: number };

export function createRandom(seed: number): Random {
  let state = seed;
  return (from = 0, to = 1) => {
    state = (state * 16807) % 2147483647;
    return from + (state / 2147483647) * (to - from);
  };
}

export function lathe(points: [number, number][], sides: number) {
  return new LatheGeometry(points.map(([x, y]) => new Vector2(x, y)), sides);
}

export const rock = (radius: number, detail = 0) => new IcosahedronGeometry(radius, detail);

export function cutBlock(width: number, height: number, depth: number, cut: number, random?: Random) {
  const x = width / 2 - cut;
  const y = height / 2 - cut;
  const corner = () => cut * 0.9 + (random?.(0, cut * 1.4) ?? 0);
  const [a, b, c, d] = [corner(), corner(), corner(), corner()];
  const outline = new Shape(
    [
      [-x + a, -y],
      [x - b, -y],
      [x, -y + b],
      [x, y - c],
      [x - c, y],
      [-x + d, y],
      [-x, y - d],
      [-x, -y + a],
    ].map(([px, py]) => new Vector2(px, py)),
  );
  const block = new ExtrudeGeometry(outline, {
    depth: depth - cut * 2,
    bevelEnabled: true,
    bevelThickness: cut,
    bevelSize: cut,
    bevelSegments: 1,
  });
  return block.translate(0, 0, -depth / 2 + cut);
}

export function place(position: [number, number, number], rotation: [number, number, number] = [0, 0, 0], scale: [number, number, number] = [1, 1, 1]) {
  return new Matrix4().compose(new Vector3(...position), new Quaternion().setFromEuler(new Euler(...rotation)), new Vector3(...scale));
}

export function archOutline(radius: number, spring: number) {
  const outline = new Shape().moveTo(-radius, 0.03).lineTo(radius, 0.03).lineTo(radius, spring);
  for (let step = 1; step < 8; step++) {
    const angle = (step / 8) * Math.PI;
    outline.lineTo(Math.cos(angle) * radius, spring + Math.sin(angle) * radius);
  }
  return outline.lineTo(-radius, spring) as Shape;
}

export function mortarWall(halfWidth: number, height: number, openings: Opening[]) {
  const outline = new Shape(
    [
      [-halfWidth, 0],
      [halfWidth, 0],
      [halfWidth, height],
      [-halfWidth, height],
    ].map(([x, y]) => new Vector2(x, y)),
  );
  for (const { x, spring, radius } of openings) {
    const edge = radius + 0.15;
    outline.holes.push(
      new Path().moveTo(x - edge, 0.01).lineTo(x + edge, 0.01).lineTo(x + edge, spring).absarc(x, spring, edge, 0, Math.PI),
    );
  }
  return new ShapeGeometry(outline, 8);
}

type WallStone = { along: number; y: number; width: number; height: number };

export function courses(random: Random, from: number, to: number, top: number, openings: Opening[] = []): WallStone[] {
  const stones: WallStone[] = [];
  const inOpening = (along: number, y: number, gap: number) =>
    openings.some(({ x, spring, radius }) =>
      y < spring ? Math.abs(along - x) < radius + gap : Math.hypot(along - x, y - spring) < radius + gap,
    );
  for (let y = 0; y < top; ) {
    const height = random(0.62, 1);
    for (let along = from - random(0, 0.8); along < to; ) {
      const width = random(0.9, 1.9);
      const left = along;
      const crossesOpening = [0, 1, 2, 3, 4, 5].some((step) => {
        const point = left + (step * width) / 5;
        return inOpening(point, y + height * 0.1, 0.1) || inOpening(point, y + height * 0.9, 0.1);
      });
      if (!crossesOpening) {
        stones.push({ along: left + width / 2, y: y + height / 2, width: width - 0.05, height: height - 0.05 });
      } else {
        for (const [column, row] of [[0, 0], [1, 0], [2, 0], [0, 1], [1, 1], [2, 1]] as const) {
          const point = left + ((column + 0.5) * width) / 3;
          const middle = y + ((row + 0.5) * height) / 2;
          if (!inOpening(point, middle, 0.16)) {
            stones.push({ along: point, y: middle, width: width / 3 - 0.03, height: height / 2 - 0.03 });
          }
        }
      }
      along += width;
    }
    y += height;
  }
  return stones;
}

export function backWall(random: Random, halfWidth: number, top: number, z: number, openings: Opening[]): Stone[] {
  return courses(random, -halfWidth, halfWidth, top, openings).map(({ along, y, width, height }) => ({
    x: along, y, z: z + random(-0.09, 0.09), width, height, depth: 0.8, turn: 0, tilt: 0,
  }));
}

export function sideWalls(random: Random, x: number, from: number, to: number, top: number): Stone[] {
  return [-1, 1].flatMap((side) =>
    courses(random, from, to, top).map(({ along, y, width, height }) => ({
      x: side * (x + random(-0.08, 0.08)), y, z: along, width: 0.8, height, depth: width, turn: 0, tilt: 0,
    })),
  );
}

export function arch(random: Random, { x, spring, radius }: Opening, z: number): Stone[] {
  const count = 9;
  const rows = Math.round(spring / 0.55);
  const curve = Array.from({ length: count }, (_, index) => {
    const angle = ((index + 0.5) / count) * Math.PI;
    const top = index === (count - 1) / 2;
    return {
      x: x + Math.cos(angle) * (radius + 0.27),
      y: spring + Math.sin(angle) * (radius + 0.27),
      z: z + (top ? 0.1 : 0),
      width: top ? 0.8 : 0.62,
      height: ((radius + 0.16) * Math.PI) / count,
      depth: 1.05,
      turn: 0,
      tilt: angle,
    };
  });
  const sides = [-1, 1].flatMap((side) =>
    Array.from({ length: rows }, (_, row) => ({
      x: x + side * (radius + 0.27),
      y: ((row + 0.5) * spring) / rows,
      z,
      width: random(0.6, 0.72),
      height: spring / rows - 0.03,
      depth: 1.05,
      turn: 0,
      tilt: 0,
    })),
  );
  return [...curve, ...sides];
}

export function paving(random: Random, from: number, to: number, halfWidth: number): Stone[] {
  const stones: Stone[] = [];
  for (let z = from; z < to; ) {
    const depth = random(0.95, 1.5);
    for (let x = -halfWidth - random(0, 0.9); x < halfWidth; ) {
      const width = random(1, 2);
      stones.push({
        x: x + width / 2, y: -0.2 + random(-0.03, 0.015), z: z + depth / 2,
        width: width - 0.05, height: 0.4, depth: depth - 0.05, turn: 0, tilt: random(-0.008, 0.008),
      });
      x += width;
    }
    z += depth;
  }
  return stones;
}
