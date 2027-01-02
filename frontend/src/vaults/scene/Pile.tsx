import { useMemo } from 'react';
import { Color, CylinderGeometry, PlaneGeometry } from 'three';
import { mostCoins, mostGems, type Treasure } from '../treasure';
import { materials } from './materials';
import { Block, Instances, Solid } from './parts';
import { createRandom, lathe, place } from './shapes';

export const coin = lathe([[0, 0.022], [0.105, 0.022], [0.118, 0.034], [0.155, 0.034], [0.165, 0.014], [0.165, -0.034], [0, -0.034]], 8);
const gem = lathe([[0, -0.2], [0.2, 0], [0.13, 0.1], [0, 0.1]], 6);

const heaps = [
  { x: 0, z: 0, radius: 1, height: 1 },
  { x: -0.62, z: 0.22, radius: 0.62, height: 0.55 },
  { x: 0.58, z: 0.3, radius: 0.55, height: 0.42 },
];

function heightAt(x: number, z: number) {
  return Math.max(
    ...heaps.map((heap) => heap.height * Math.max(0, 1 - Math.hypot(x - heap.x, z - heap.z) / heap.radius) ** 1.15),
  );
}

const random = createRandom(7);
const spots = Array.from({ length: mostCoins }, (_, index) => {
  const reach = Math.sqrt(random()) * (index % 16 === 0 ? 1.42 : 1.1);
  const angle = random(0, Math.PI * 2);
  const spot = { x: Math.cos(angle) * reach * 1.12, z: Math.sin(angle) * reach, lift: random(0.01, 0.1), turn: random(0, 6.3), tipX: random(-0.42, 0.42), tipZ: random(-0.42, 0.42) };
  return index === 0 ? { ...spot, x: 0, z: 0.5, lift: 0, tipX: 0, tipZ: 0 } : spot;
});
const coinColours = spots.map(({ lift }) => new Color().setHSL(0.09 + random(0, 0.03), 0.5, 0.6 + 0.38 * Math.min(1, lift / 0.08)));
const gemSpots = Array.from({ length: mostGems }, (_, index) => {
  const angle = random(0, Math.PI * 2);
  const reach = random(0.15, 1);
  return {
    x: Math.cos(angle) * reach,
    z: Math.sin(angle) * reach * 0.9 + 0.1,
    turn: [random(-0.7, 0.7), random(0, 6), random(-0.7, 0.7)] as [number, number, number],
    size: random(0.75, 1.25),
    material: index % 4 === 3 ? materials.crystal : materials.ruby,
  };
});

const mound = new PlaneGeometry(2.6, 2.6, 40, 40).rotateX(-Math.PI / 2);
{
  const points = mound.getAttribute('position');
  for (let index = 0; index < points.count; index++) {
    points.setY(index, heightAt(points.getX(index), points.getZ(index)) || -0.3);
  }
}

function coinMatrices({ spread, height }: Treasure) {
  const nudge = 0.04;
  const steepness = height / spread / (2 * nudge);
  return spots.map(({ x, z, lift, turn, tipX, tipZ }, index) => {
    const y = heightAt(x, z) * height;
    if (y < 0.04) {
      return place([x * spread, 0.06 + 0.006 * (index % 4), z * spread], [0, turn, 0]);
    }
    const slopeX = (heightAt(x + nudge, z) - heightAt(x - nudge, z)) * steepness;
    const slopeZ = (heightAt(x, z + nudge) - heightAt(x, z - nudge)) * steepness;
    return place([x * spread, y + lift, z * spread], [Math.atan(slopeZ) + tipX, 0, -Math.atan(slopeX) + tipZ]);
  });
}

export function Pile({ treasure }: { treasure: Treasure }) {
  const { coins, spread, height, chests, gems } = treasure;
  const matrices = useMemo(() => coinMatrices(treasure), [treasure]);
  return (
    <group position={[-0.85, 0, -0.9]}>
      <Instances geometry={coin} material={materials.gold} matrices={matrices} colours={coinColours} count={coins} />
      <Solid geometry={mound} material={materials.mound} visible={coins > 90} position={[0, -0.03, 0]} scale={[spread, height || 0.001, spread]} />
      {gemSpots.map(({ x, z, turn, size, material }, index) => (
        <Solid
          key={index}
          visible={index < gems}
          geometry={gem}
          material={material}
          position={[x * spread, heightAt(x, z) * height + 0.16, z * spread]}
          rotation={turn}
          scale={size}
        />
      ))}
      <Chest position={[-2.35, 0, 0.45]} turn={0.5} fill={chests[0]} />
      <Chest position={[1.55, 0, -1.75]} turn={-0.45} fill={chests[1]} />
    </group>
  );
}

const [chestWidth, chestDepth, chestHeight] = [1.35, 0.85, 0.62];
const chestCoins = 110;
const halfRound = (radius: number, width: number) =>
  new CylinderGeometry(radius, radius, width, 5, 1, false, -Math.PI / 2, Math.PI).rotateZ(Math.PI / 2);
const lid = halfRound(chestDepth / 2 + 0.05, chestWidth + 0.1);
const lidBand = halfRound(chestDepth / 2 + 0.1, 0.15);
const chestSpots = Array.from({ length: chestCoins }, () => ({
  x: random(-0.5, 0.5), z: random(-0.26, 0.26), depth: random(0.8, 1), turn: [random(-0.6, 0.6), random(0, 6), random(-0.6, 0.6)] as [number, number, number],
}));
const chestColours = chestSpots.map(() => new Color().setHSL(0.1, 0.5, random(0.68, 0.98)));

export function Chest({ position, turn, fill }: { position: [number, number, number]; turn: number; fill: number }) {
  const matrices = useMemo(
    () =>
      chestSpots.map(({ x, z, depth, turn: tip }) =>
        place([x, 0.1 + (chestHeight - 0.2) * fill + 0.26 * fill * (1 - (x / 0.57) ** 2) * (1 - (z / 0.31) ** 2) * depth, z], tip),
      ),
    [fill],
  );
  return (
    <group position={position} rotation-y={turn}>
      <Block size={[chestWidth, 0.1, chestDepth]} material={materials.wood} position={[0, 0.05, 0]} />
      {[-1, 1].map((side) => (
        <group key={side}>
          <Block size={[chestWidth, chestHeight, 0.1]} material={materials.wood} position={[0, chestHeight / 2, (side * chestDepth) / 2]} />
          <Block size={[0.1, chestHeight, chestDepth]} material={materials.wood} position={[(side * chestWidth) / 2, chestHeight / 2, 0]} />
          <Block size={[0.15, chestHeight + 0.04, 0.07]} material={materials.iron} position={[side * 0.5, chestHeight / 2, chestDepth / 2 + 0.07]} />
        </group>
      ))}
      <Block size={[0.3, 0.32, 0.12]} material={materials.gold} position={[0, chestHeight - 0.14, chestDepth / 2 + 0.09]} />
      <group position={[0, chestHeight, -chestDepth / 2]} rotation-x={-1.1}>
        <Solid geometry={lid} material={materials.wood} position={[0, 0, chestDepth / 2]} />
        {[-0.5, 0.5].map((x) => (
          <Solid key={x} geometry={lidBand} material={materials.iron} position={[x, 0, chestDepth / 2]} />
        ))}
      </group>
      <Instances geometry={coin} material={materials.gold} matrices={matrices} colours={chestColours} count={Math.ceil(chestCoins * fill)} />
    </group>
  );
}
