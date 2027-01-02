import { useThree, type ThreeElements } from '@react-three/fiber';
import { useLayoutEffect, useMemo, useRef } from 'react';
import { Color, type BufferGeometry, type InstancedMesh, type Material, type Matrix4, type SpotLight } from 'three';
import { materials } from './materials';
import { createRandom, cutBlock, lathe, place, type Stone } from './shapes';

type Triple = [number, number, number];

type InstancesProps = {
  geometry: BufferGeometry;
  material: Material;
  matrices: Matrix4[];
  colours: Color[];
  count?: number;
};

export function Instances({ geometry, material, matrices, colours, count = matrices.length }: InstancesProps) {
  const mesh = useRef<InstancedMesh>(null);
  const invalidate = useThree((state) => state.invalidate);
  useLayoutEffect(() => {
    const instances = mesh.current!;
    matrices.forEach((matrix, index) => instances.setMatrixAt(index, matrix));
    colours.forEach((colour, index) => instances.setColorAt(index, colour));
    instances.instanceMatrix.needsUpdate = true;
    instances.instanceColor!.needsUpdate = true;
    instances.count = count;
    invalidate();
  }, [matrices, colours, count, invalidate]);
  return <instancedMesh ref={mesh} args={[geometry, material, matrices.length]} castShadow receiveShadow frustumCulled={false} />;
}

const stoneRandom = createRandom(77);
const stoneShapes = Array.from({ length: 6 }, () => cutBlock(1, 1, 1, 0.075, stoneRandom));

export function Stones({ stones, material }: { stones: Stone[]; material: Material }) {
  const groups = useMemo(() => {
    const random = createRandom(stones.length + 5);
    return stoneShapes.map((geometry, shape) => {
      const mine = stones.filter((_, index) => index % stoneShapes.length === shape);
      return {
        geometry,
        matrices: mine.map((stone) =>
          place([stone.x, stone.y, stone.z], [0, stone.turn, stone.tilt], [stone.width, stone.height, stone.depth]),
        ),
        colours: mine.map(() => new Color().setHSL(0.72 + random(-0.09, 0.06), random(0.05, 0.4), random(0.66, 0.96))),
      };
    });
  }, [stones]);
  return groups.map(
    ({ geometry, matrices, colours }, index) =>
      matrices.length > 0 && (
        <Instances key={`${index}-${matrices.length}`} geometry={geometry} material={material} matrices={matrices} colours={colours} />
      ),
  );
}

export function Solid(props: ThreeElements['mesh']) {
  return <mesh castShadow receiveShadow {...props} />;
}

export function Block({ size, ...rest }: ThreeElements['mesh'] & { size: Triple }) {
  const [width, height, depth] = size;
  const geometry = useMemo(() => cutBlock(width, height, depth, Math.min(width, height, depth) * 0.16), [width, height, depth]);
  return <Solid geometry={geometry} {...rest} />;
}

export function Beam(props: Omit<ThreeElements['mesh'], 'material'> & { size: Triple }) {
  return <Block material={materials.wood} {...props} />;
}

const cup = lathe([[0.05, 0], [0.2, 0.1], [0.22, 0.26], [0.02, 0.2]], 6);
const flame = lathe([[0, 0], [0.17, 0.16], [0.13, 0.36], [0, 0.72]], 5);
const ember = lathe([[0, 0], [0.1, 0.12], [0.07, 0.24], [0, 0.44]], 5);

export function Torch({ position }: { position: Triple }) {
  return (
    <group position={position}>
      <Solid material={materials.wood} rotation-x={0.3}>
        <cylinderGeometry args={[0.1, 0.05, 0.85, 5]} />
      </Solid>
      <Solid geometry={cup} material={materials.iron} position={[0, 0.34, 0.12]} />
      <mesh geometry={flame} material={materials.flame} position={[0, 0.52, 0.14]} />
      <mesh geometry={ember} material={materials.ember} position={[0.02, 0.52, 0.24]} />
    </group>
  );
}

export function TorchLight({ position }: { position: Triple }) {
  return <pointLight color="#ff8f42" intensity={25} distance={9} decay={1.8} position={position} />;
}

const shard = (height: number) => lathe([[0, 0], [0.12, 0], [0.17, height * 0.7], [0, height]], 5);
const shards = [
  { geometry: shard(1), lean: 0, x: 0, z: 0 },
  { geometry: shard(0.66), lean: 0.5, x: -0.16, z: 0.05 },
  { geometry: shard(0.74), lean: -0.55, x: 0.17, z: -0.05 },
  { geometry: shard(0.4), lean: 0.95, x: -0.25, z: 0.08 },
  { geometry: shard(0.45), lean: -1, x: 0.27, z: 0.03 },
];

export function Crystals({ position, lean, size }: { position: Triple; lean: number; size: number }) {
  return (
    <group position={position} rotation-z={lean} scale={size}>
      {shards.map((piece) => (
        <Solid key={piece.lean} geometry={piece.geometry} material={materials.crystal} position={[piece.x, 0, piece.z]} rotation={[0, piece.lean * 2, piece.lean]} />
      ))}
      <pointLight color="#43e6dd" intensity={2} distance={4} decay={1.8} position={[0, 0.5, 1.1]} />
    </group>
  );
}

export function KeyLight({ from, to, intensity, angle, shadows }: { from: Triple; to: Triple; intensity: number; angle: number; shadows: boolean }) {
  const light = useRef<SpotLight>(null);
  const [x, y, z] = to;
  useLayoutEffect(() => {
    light.current!.target.position.set(x, y, z);
    light.current!.target.updateMatrixWorld();
  }, [x, y, z]);
  return (
    <spotLight
      ref={light}
      color="#ffe0ac"
      position={from}
      intensity={intensity}
      angle={angle}
      penumbra={0.8}
      distance={30}
      decay={1.6}
      castShadow={shadows}
      shadow-mapSize={[2048, 2048]}
      shadow-bias={-0.0004}
      shadow-normalBias={0.012}
      shadow-radius={2.5}
      shadow-camera-near={2}
      shadow-camera-far={24}
    />
  );
}
