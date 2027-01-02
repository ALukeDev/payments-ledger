import { useMemo, useState } from 'react';
import { CylinderGeometry } from 'three';
import { treasureFor } from '../treasure';
import { Dwarf } from './Dwarf';
import { materials } from './materials';
import { Beam, Crystals, KeyLight, Solid, Stones, Torch, TorchLight } from './parts';
import { Pile } from './Pile';
import { arch, backWall, createRandom, mortarWall, paving, sideWalls } from './shapes';

const tunnel = { x: 3, spring: 1.2, radius: 1.25 };
const back = -4.2;
const top = 8;
const tunnelShape = new CylinderGeometry(1.5, 1.5, 4.6, 9, 3, true).rotateX(Math.PI / 2);

type Props = {
  balance: number;
  carried: number | null;
  active: boolean;
  shadows: boolean;
  onGone: () => void;
};

export function Vault({ balance, carried, active, shadows, onGone }: Props) {
  const [lifted, setLifted] = useState(false);
  const inPile = carried === null || lifted ? balance : balance + carried;
  const { stones, floor, mortar } = useMemo(() => {
    const random = createRandom(42);
    return {
      stones: [
        ...backWall(random, 5.9, top, back - 0.3, [tunnel]),
        ...sideWalls(random, 5.6, -4.6, 6, top),
        ...arch(random, tunnel, back + 0.05),
      ],
      floor: paving(random, -9, 6, 6),
      mortar: mortarWall(7, top + 0.5, [tunnel]),
    };
  }, []);
  const treasure = useMemo(() => treasureFor(inPile), [inPile]);

  return (
    <group visible={active}>
      <Stones stones={stones} material={materials.stone} />
      <Stones stones={floor} material={materials.floor} />
      <Solid geometry={mortar} material={materials.mortar} position={[0, 0, back + 0.02]} />
      {[-1, 1].map((side) => (
        <mesh key={side} receiveShadow material={materials.mortar} position={[side * 5.25, 4, 2]} rotation-y={(-side * Math.PI) / 2}>
          <planeGeometry args={[16, 9]} />
        </mesh>
      ))}
      <mesh receiveShadow material={materials.mortar} position={[0, -0.12, -1]} rotation-x={-Math.PI / 2}>
        <planeGeometry args={[16, 17, 6, 6]} />
      </mesh>
      <mesh receiveShadow geometry={tunnelShape} material={materials.tunnel} position={[tunnel.x, tunnel.spring, back - 2.4]} />
      <mesh material={materials.black} position={[3, 2, -8.9]}>
        <planeGeometry args={[9, 7]} />
      </mesh>
      {[-3.3, 0.2].map((z) => (
        <group key={z} position-z={z}>
          <Beam size={[11, 0.6, 0.6]} position={[0, 4.9, 0]} />
          {[-1, 1].map((side) => (
            <group key={side}>
              <Beam size={[0.56, 4.8, 0.56]} position={[side * 4.85, 2.35, 0]} />
              <Beam size={[0.28, 1.7, 0.28]} position={[side * 4.3, 4.15, 0]} rotation-z={side * 0.8} />
            </group>
          ))}
        </group>
      ))}
      {[-2.5, 0.55].map((x) => (
        <group key={x}>
          <Torch position={[x, 2.8, -3.65]} />
          <TorchLight position={[x, 3.6, -2.95]} />
        </group>
      ))}
      <Crystals position={[-4.4, 0, -2.5]} lean={-0.25} size={1.15} />
      <Crystals position={[4.55, 0, -0.9]} lean={0.3} size={0.8} />
      <pointLight color="#ff8a3c" intensity={9} distance={6} decay={1.6} position={[tunnel.x - 0.5, 1.6, back - 2.2]} />
      <KeyLight shadows={shadows} from={[-3.2, 7.6, 6.2]} to={[0.2, 0.4, -0.8]} intensity={105} angle={0.62} />
      <Pile treasure={treasure} />
      {active && carried !== null && <Dwarf amount={carried} onLift={() => setLifted(true)} onGone={onGone} />}
    </group>
  );
}
