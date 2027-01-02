import { useFrame, type ThreeEvent } from '@react-three/fiber';
import { useLayoutEffect, useMemo, useRef } from 'react';
import { ExtrudeGeometry, MeshBasicMaterial, Shape, ShapeGeometry, Vector2, type Group, type PointLight } from 'three';
import { prefersReducedMotion } from '../support';
import { materials } from './materials';
import { Beam, Block, Crystals, KeyLight, Solid, Stones, Torch, TorchLight } from './parts';
import { arch, archOutline, backWall, createRandom, mortarWall, paving, rock, sideWalls, type Stone } from './shapes';

export const doorGap = 3.6;
export const doorX = (index: number, doors: number) => (index - (doors - 1) / 2) * doorGap;

const spring = 1.45;
const top = 9.5;
const torchZ = -2.15;
const postX = (post: number, doors: number) => (post - doors / 2) * doorGap;
const ajar = 0.45;
const mostTorchLights = 5;

type Props = {
  accounts: number;
  pointed: number | null;
  entering: number | null;
  active: boolean;
  shadows: boolean;
  onPoint: (door: number | null) => void;
  onChoose: (door: number) => void;
};

export function Hall({ accounts, pointed, entering, active, shadows, onPoint, onChoose }: Props) {
  const doors = accounts + 1;
  const undug = doorX(accounts, doors);
  const half = Math.max(7.3, (doors * doorGap) / 2 + 1.9);
  const { stones, floor, mortar } = useMemo(() => {
    const random = createRandom(20);
    const openings = Array.from({ length: doors }, (_, door) => ({ x: doorX(door, doors), spring, radius: 1.08 }));
    return {
      stones: [
        ...backWall(random, half + 1.7, top, -3.35, openings),
        ...sideWalls(random, half, -4, 8, top),
        ...openings.flatMap((opening) => arch(random, opening, -3)),
        ...rubble(undug),
      ],
      floor: paving(random, -6, 8, half + 0.2),
      mortar: mortarWall(half + 1.7, top + 0.5, openings),
    };
  }, [doors, half, undug]);

  const torches = useMemo(
    () => Array.from({ length: doors + 1 }, (_, post) => postX(post, doors)).filter((_, post) => doors === 1 || (post > 0 && post < doors)),
    [doors],
  );
  const openDoor = entering ?? pointed;

  return (
    <group visible={active}>
      <TorchLights torches={torches} />
      <DoorLight x={openDoor !== null && openDoor < accounts ? doorX(openDoor, doors) : null} walkingIn={entering !== null} />
      <Stones stones={stones} material={materials.stone} />
      <Stones stones={floor} material={materials.floor} />
      <Solid geometry={mortar} material={materials.mortar} position={[0, 0, -3.1]} />
      <Surroundings half={half} />
      {Array.from({ length: doors + 1 }, (_, post) => {
        const x = postX(post, doors);
        return (
          <group key={post}>
            <Beam size={[0.55, 5.5, 0.55]} position={[x, 2.7, -2.55]} />
            {torches.includes(x) && <Torch position={[x, 2.5, torchZ]} />}
          </group>
        );
      })}
      <Beam size={[half * 2, 0.6, 0.6]} position={[0, 5.15, -2.5]} />
      {Array.from({ length: accounts }, (_, door) => (
        <Door key={door} x={doorX(door, doors)} blue={door % 2 === 1} open={entering === door ? 1 : pointed === door ? ajar : 0} />
      ))}
      <Pickaxe x={undug + 1.15} />
      <Crystals position={[undug + 1.4, 0, -2.2]} lean={-0.15} size={0.95} />
      <Crystals position={[-half + 0.9, 0, -1.9]} lean={-0.2} size={1.2} />
      {Array.from({ length: doors }, (_, door) => (
        <mesh
          key={door}
          position={[doorX(door, doors), 1.3, -2.5]}
          material={materials.untouchedByLight}
          {...(active && {
            onPointerOver: () => onPoint(door),
            onPointerOut: () => onPoint(null),
            onClick: (event: ThreeEvent<MouseEvent>) => {
              event.stopPropagation();
              onChoose(door);
            },
          })}
        >
          <boxGeometry args={[2.3, 2.6, 0.4]} />
        </mesh>
      ))}
      <KeyLight shadows={shadows} from={[-2.5, 8, 7.5]} to={[0, 1, -3]} intensity={130} angle={Math.min(1.1, 0.72 + Math.max(0, half - 7.3) * 0.05)} />
    </group>
  );
}

function TorchLights({ torches }: { torches: number[] }) {
  const lights = useRef<Group>(null);
  useFrame(({ camera }) => {
    const nearest = [...torches].sort((a, b) => Math.abs(a - camera.position.x) - Math.abs(b - camera.position.x));
    lights.current!.children.forEach((light, index) => light.position.setX(nearest[index]!));
  });
  return (
    <group ref={lights}>
      {torches.slice(0, mostTorchLights).map((x) => (
        <TorchLight key={x} position={[x, 3.3, torchZ + 0.7]} />
      ))}
    </group>
  );
}

function DoorLight({ x, walkingIn }: { x: number | null; walkingIn: boolean }) {
  const light = useRef<PointLight>(null);
  const goal = x === null ? 0 : walkingIn ? 22 : 18;
  useFrame(({ invalidate }, elapsed) => {
    const { intensity } = light.current!;
    if (intensity === goal) {
      return;
    }
    const step = prefersReducedMotion() ? Infinity : Math.min(elapsed, 0.05) * 90;
    light.current!.intensity = intensity < goal ? Math.min(goal, intensity + step) : Math.max(goal, intensity - step);
    invalidate();
  });
  useLayoutEffect(() => {
    if (x !== null) {
      light.current!.position.set(x - 0.1, 1.3, -3.9);
    }
  }, [x]);
  return <pointLight ref={light} color="#ffbf3a" intensity={0} distance={4.5} decay={1.6} />;
}

function Surroundings({ half }: { half: number }) {
  return (
    <>
      {[-1, 1].map((side) => (
        <mesh key={side} receiveShadow material={materials.mortar} position={[side * (half - 0.35), 4.5, 2]} rotation-y={(-side * Math.PI) / 2}>
          <planeGeometry args={[16, 10]} />
        </mesh>
      ))}
      <mesh receiveShadow material={materials.mortar} position={[0, -0.12, 1]} rotation-x={-Math.PI / 2}>
        <planeGeometry args={[half * 2 + 4, 14, 12, 6]} />
      </mesh>
      <mesh material={materials.black} position={[0, 3, -6]}>
        <planeGeometry args={[half * 2 + 4, 8]} />
      </mesh>
    </>
  );
}

function rubble(x: number): Stone[] {
  const random = createRandom(31);
  const filling = [[-0.55, 0.4, 0.95], [0.35, 0.45, 1.05], [-0.1, 1.15, 0.9], [0.75, 1.1, 0.6], [-0.65, 1.05, 0.6], [-0.45, 1.7, 0.6]] as const;
  const spilled = [[-1.1, -1.7, 0.45], [0.9, -1.5, 0.6], [1.3, -1, 0.32], [-0.5, -1.5, 0.28]] as const;
  return [
    ...filling.map(([dx, y, size]) => ({
      x: x + dx, y, z: -3.35 + random(-0.15, 0.1), width: size, height: size * 0.85, depth: 0.8, turn: random(-0.3, 0.3), tilt: random(-0.3, 0.3),
    })),
    ...spilled.map(([dx, z, size]) => ({
      x: x + dx, y: size * 0.32, z, width: size, height: size * 0.7, depth: size, turn: random(0, 2), tilt: random(-0.3, 0.3),
    })),
  ];
}

const leafShape = new ExtrudeGeometry(archOutline(1.05, spring), { depth: 0.16, bevelThickness: 0.04, bevelSize: 0.01, bevelSegments: 1 });
const glowShape = new ShapeGeometry(archOutline(1.5, 1.6));
const shieldShape = new ExtrudeGeometry(
  new Shape([[-0.34, 0.38], [0.34, 0.38], [0.34, -0.05], [0, -0.45], [-0.34, -0.05]].map(([x, y]) => new Vector2(x, y))),
  { depth: 0.08, bevelThickness: 0.05, bevelSize: 0.05, bevelSegments: 1 },
);
const stud = rock(0.075);
const jewel = rock(0.19);

function Door({ x, blue, open }: { x: number; blue: boolean; open: number }) {
  const hinge = useRef<Group>(null);
  const now = useRef(0);
  const glow = useMemo(() => new MeshBasicMaterial({ color: '#ffc84a', transparent: true, opacity: 0, toneMapped: false }), []);
  useFrame(({ invalidate }, elapsed) => {
    if (now.current === open) {
      return;
    }
    const step = prefersReducedMotion() ? 1 : Math.min(elapsed, 0.05) * 2.2;
    now.current = now.current < open ? Math.min(open, now.current + step) : Math.max(open, now.current - step);
    hinge.current!.rotation.y = now.current * 1.5;
    glow.opacity = Math.min(1, now.current * 2.5);
    invalidate();
  });
  return (
    <>
      <group ref={hinge} position={[x - 1.05, 0, -3.05]}>
        <group position-x={1.05}>
          <Solid geometry={leafShape} material={materials.door} position={[0, 0, -0.1]} />
          {[-0.63, -0.21, 0.21, 0.63].map((bar) => (
            <Block key={bar} size={[0.05, 2.05 - Math.abs(bar) * 0.5, 0.05]} material={materials.iron} position={[bar, 1.05, 0.1]} />
          ))}
          {[0.5, 1.5].map((y) => (
            <group key={y} position-y={y}>
              <Block size={[2.02, 0.24, 0.12]} material={materials.iron} position={[0, 0, 0.14]} />
              {[-0.84, -0.42, 0.42, 0.84].map((along) => (
                <Solid key={along} geometry={stud} material={materials.gold} position={[along, 0, 0.22]} />
              ))}
            </group>
          ))}
          <Solid geometry={shieldShape} material={materials.gold} position={[0, 1.55, 0.18]} />
          <Solid geometry={jewel} material={blue ? materials.crystal : materials.ruby} position={[0, 1.58, 0.36]} />
          <Solid material={materials.gold} position={[0.72, 0.98, 0.17]} rotation-x={-0.2}>
            <torusGeometry args={[0.15, 0.035, 4, 8]} />
          </Solid>
        </group>
      </group>
      <mesh geometry={glowShape} material={glow} position={[x, 0, -4.9]} />
    </>
  );
}

function Pickaxe({ x }: { x: number }) {
  return (
    <group position={[x, 0.85, -1.75]} rotation={[-0.3, 0.2, 0.35]}>
      <Solid material={materials.wood}>
        <cylinderGeometry args={[0.05, 0.065, 1.75, 5]} />
      </Solid>
      {[-1, 1].map((side) => (
        <Solid key={side} material={materials.iron} position={[side * 0.3, 0.76, 0]} rotation-z={-side * 1.8}>
          <coneGeometry args={[0.11, 0.62, 4]} />
        </Solid>
      ))}
      <Block size={[0.22, 0.24, 0.2]} material={materials.iron} position={[0, 0.8, 0]} />
    </group>
  );
}
