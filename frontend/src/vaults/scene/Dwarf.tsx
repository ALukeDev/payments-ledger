import { useFrame } from '@react-three/fiber';
import { useEffect, useMemo, useRef, useState } from 'react';
import { CatmullRomCurve3, Color, ConeGeometry, CylinderGeometry, TorusGeometry, Vector3, type Group } from 'three';
import { loadFor, type Load } from '../loads';
import { materials } from './materials';
import { Block, Instances, Solid } from './parts';
import { Chest, coin } from './Pile';
import { createRandom, lathe, place, rock } from './shapes';

const liftingTime = 1.1;
const walkingTime = 6;
const strides = 44;

const route = new CatmullRomCurve3(
  [[1.05, 1.15], [1.6, 1.75], [2.35, 1.5], [2.8, 0.1], [2.95, -1.9], [3, -4.2], [3.3, -8]].map(([x, z]) => new Vector3(x, 0, z)),
);

const tunic = lathe([[0, 0.24], [0.44, 0.24], [0.5, 0.42], [0.45, 0.7], [0.3, 0.96], [0, 1]], 8);
const belt = lathe([[0.46, 0.44], [0.53, 0.46], [0.53, 0.6], [0.44, 0.62]], 8);
const face = rock(0.33, 1);
const nose = rock(0.145);
const eye = rock(0.048, 1);
const lump = rock(0.1);
const hand = rock(0.13);
const moustache = new ConeGeometry(0.105, 0.42, 5);
const locks = (
  [[0, 0.24, 0.24, 0.86, -0.42], [-0.19, 0.19, 0.19, 0.64, -0.42], [0.19, 0.19, 0.19, 0.66, -0.42], [-0.3, 0.07, 0.15, 0.46, -0.3], [0.3, 0.07, 0.15, 0.44, -0.3]] as const
).map(([x, z, width, length, out]) => ({
  x, z, out, geometry: new ConeGeometry(width, length, 5).rotateX(Math.PI).translate(0, -length / 2, 0),
}));
const hat = lathe([[0.42, -0.05], [0.44, 0.03], [0.34, 0.24], [0.25, 0.46], [0.16, 0.7], [0.08, 0.9], [0, 1]], 7);
{
  const points = hat.getAttribute('position');
  for (let index = 0; index < points.count; index++) {
    const y = Math.max(0, points.getY(index));
    points.setXYZ(
      index,
      points.getX(index) + 0.34 * y ** 2.4,
      y > 0 ? y - 0.36 * y ** 3 : points.getY(index),
      points.getZ(index) - 0.28 * y * y,
    );
  }
}
const brim = new TorusGeometry(0.4, 0.07, 4, 8).rotateX(Math.PI / 2);
const ankle = new CylinderGeometry(0.14, 0.13, 0.26, 6);
const sleeve = new CylinderGeometry(0.15, 0.1, 0.46, 6).translate(0, -0.2, 0);
const sack = lathe([[0, 0], [0.3, 0.04], [0.4, 0.26], [0.34, 0.5], [0.12, 0.66], [0.18, 0.78], [0, 0.72]], 7);
const shaft = new CylinderGeometry(0.045, 0.045, 1, 5);
const tyre = new TorusGeometry(0.23, 0.065, 4, 9).rotateY(Math.PI / 2);

const sides = [-1, 1] as const;
const pushing = -1.05;
const reach: Record<Load, [number, number]> = {
  coin: [0, -1.5],
  bag: [0, -2.5],
  barrow: [pushing, pushing],
  cart: [pushing, pushing],
};

type Props = { amount: number; onLift: () => void; onGone: () => void };

export function Dwarf({ amount, onLift, onGone }: Props) {
  const load = loadFor(amount);
  const [lifted, setLifted] = useState(false);
  const whole = useRef<Group>(null);
  const body = useRef<Group>(null);
  const head = useRef<Group>(null);
  const legs = useRef<Group>(null);
  const wheels = useRef<Group>(null);
  const time = useRef(0);
  const tell = useRef({ onLift, onGone });
  useEffect(() => {
    tell.current = { onLift, onGone };
  });

  useFrame(({ invalidate }, elapsed) => {
    if (time.current >= liftingTime + walkingTime) {
      return;
    }
    time.current += Math.min(elapsed, 0.1);
    const walked = Math.min(1, Math.max(0, (time.current - liftingTime) / walkingTime));
    const stride = walked * strides;
    const swing = Math.sin(stride);
    const bend = Math.sin(Math.min(1, time.current / liftingTime) * Math.PI);
    route.getPointAt(walked, whole.current!.position);
    const ahead = route.getTangentAt(walked);
    const facingPile = -2.3;
    const facing = Math.atan2(ahead.x, ahead.z);
    whole.current!.rotation.y = walked === 0 && load !== 'barrow' && load !== 'cart' ? facingPile * bend + facing * (1 - bend) : facing;
    body.current!.rotation.set(bend * 0.45, 0, swing * 0.07);
    body.current!.position.y = walked === 0 ? 0 : Math.abs(Math.sin(stride)) * 0.05;
    head.current!.rotation.z = -swing * 0.06;
    legs.current!.children.forEach((leg, index) => {
      leg.rotation.x = swing * (index === 0 ? 0.7 : -0.7);
    });
    wheels.current?.children.forEach((wheel) => {
      wheel.rotation.x = stride * 1.4;
    });
    if (!lifted && time.current >= liftingTime / 2) {
      setLifted(true);
      tell.current.onLift();
    }
    if (time.current >= liftingTime + walkingTime) {
      tell.current.onGone();
    }
    invalidate();
  });

  return (
    <group ref={whole}>
      <group ref={body}>
        <Solid geometry={tunic} material={materials.tunic} />
        <Solid geometry={belt} material={materials.leather} />
        <Block size={[0.24, 0.22, 0.1]} material={materials.gold} position={[0, 0.53, 0.5]} />
        <group ref={head} position-y={1.08}>
          <Head />
        </group>
        <group ref={legs}>
          {sides.map((side) => (
            <group key={side} position={[side * 0.2, 0.32, 0]}>
              <Solid geometry={ankle} material={materials.leather} position-y={-0.13} />
              <Block size={[0.25, 0.17, 0.42]} material={materials.leather} position={[0, -0.235, 0.08]} />
            </group>
          ))}
        </group>
        {sides.map((side, index) => (
          <group key={side} position={[side * 0.43, 0.84, 0.05]} rotation-x={reach[load][index]!}>
            <Solid geometry={sleeve} material={materials.tunic} />
            <Solid geometry={hand} material={materials.skin} position-y={-0.48} />
            {load === 'coin' && side === 1 && lifted && (
              <Solid geometry={coin} material={materials.gold} position={[0, -0.6, -0.12]} rotation-x={0.3} scale={1.35} />
            )}
          </group>
        ))}
        {load === 'bag' && lifted && <Solid geometry={sack} material={materials.sack} position={[0.12, 0.42, -0.62]} rotation={[-0.25, 0, 0]} scale={1.15} />}
      </group>
      {load === 'barrow' && (
        <>
          <Barrow full={lifted} />
          <group ref={wheels}>
            <Wheel position={[0, 0.29, 2.15]} />
          </group>
        </>
      )}
      {load === 'cart' && (
        <>
          <Cart full={lifted} />
          <group ref={wheels}>
            {sides.flatMap((side) => [0.95, 1.75].map((z) => <Wheel key={`${side}${z}`} position={[side * 0.62, 0.29, z]} />))}
          </group>
        </>
      )}
    </group>
  );
}

function Head() {
  return (
    <>
      <Solid geometry={face} material={materials.skin} position-y={0.05} scale={[1.05, 0.9, 0.95]} />
      <Solid geometry={nose} material={materials.nose} position={[0, 0.02, 0.38]} scale={[1.1, 0.9, 1]} />
      {sides.map((side) => (
        <group key={side}>
          <Solid geometry={eye} material={materials.eye} position={[side * 0.125, 0.13, 0.3]} />
          <Solid geometry={lump} material={materials.skin} position={[side * 0.35, 0.03, 0]} scale={[0.6, 1, 0.8]} />
          <Solid geometry={lump} material={materials.beard} position={[side * 0.14, 0.225, 0.3]} rotation-z={-side * 0.25} scale={[1.25, 0.5, 0.6]} />
          <Solid geometry={moustache} material={materials.beard} position={[side * 0.17, -0.12, 0.35]} rotation-z={side * 2.2} />
        </group>
      ))}
      {locks.map(({ x, z, out, geometry }) => (
        <Solid key={x} geometry={geometry} material={materials.beard} position={[x, -0.01, z]} rotation={[out, x * 1.2, x * 0.35]} />
      ))}
      <group position={[0, 0.26, -0.01]} rotation-x={-0.1}>
        <Solid geometry={hat} material={materials.hat} />
        <Solid geometry={brim} material={materials.leather} />
        <Solid geometry={lump} material={materials.gold} position={[0.36, 0.64, -0.3]} />
      </group>
    </>
  );
}

function Wheel({ position }: { position: [number, number, number] }) {
  return (
    <group position={position}>
      <Solid geometry={tyre} material={materials.iron} />
      {[0, 1, 2].map((spoke) => (
        <Solid key={spoke} material={materials.wood} rotation-x={(spoke * Math.PI) / 3}>
          <boxGeometry args={[0.06, 0.44, 0.07]} />
        </Solid>
      ))}
    </group>
  );
}

const random = createRandom(19);
const barrowCoins = Array.from({ length: 90 }, () => {
  const x = random(-0.32, 0.32);
  const z = random(-0.37, 0.37);
  const y = 0.1 + 0.4 * (1 - (x / 0.35) ** 2) * (1 - (z / 0.41) ** 2) * random(0.8, 1);
  return place([x, y, z], [random(-0.6, 0.6), random(0, 6), random(-0.6, 0.6)]);
});
const barrowColours = barrowCoins.map(() => new Color().setHSL(0.1, 0.5, random(0.68, 0.98)));

function Barrow({ full }: { full: boolean }) {
  return (
    <>
      <group position={[0, 0.56, 1.3]}>
        <Block size={[0.8, 0.09, 0.95]} material={materials.wood} position-y={-0.12} />
        {sides.map((side) => (
          <group key={side}>
            <Block size={[0.09, 0.42, 1.08]} material={materials.wood} position={[side * 0.45, 0.06, 0]} rotation-z={-side * 0.28} />
            <Block size={[1, 0.42, 0.09]} material={materials.wood} position={[0, 0.06, side * 0.52]} rotation-x={side * 0.28} />
          </group>
        ))}
        {full && <Instances geometry={coin} material={materials.gold} matrices={barrowCoins} colours={barrowColours} />}
      </group>
      {sides.map((side) => (
        <group key={side}>
          <Solid geometry={shaft} material={materials.wood} position={[side * 0.43, 0.46, 1.4]} rotation-x={Math.PI / 2 + 0.07} scale-y={2} />
          <Solid geometry={shaft} material={materials.wood} position={[side * 0.36, 0.21, 1]} scale-y={0.42} />
        </group>
      ))}
      <Solid geometry={shaft} material={materials.iron} position={[0, 0.29, 2.15]} rotation-z={Math.PI / 2} scale-y={0.9} />
    </>
  );
}

function Cart({ full }: { full: boolean }) {
  const handle = useMemo(() => new CylinderGeometry(0.05, 0.05, 1.1, 5).rotateZ(Math.PI / 2), []);
  return (
    <>
      <Block size={[1.15, 0.12, 1.35]} material={materials.wood} position={[0, 0.46, 1.35]} />
      <Solid geometry={handle} material={materials.iron} position={[0, 0.66, 0.5]} />
      {sides.map((side) => (
        <Solid key={side} geometry={shaft} material={materials.wood} position={[side * 0.43, 0.56, 0.62]} rotation-x={-1} scale-y={0.45} />
      ))}
      <group position={[0, 0.52, 1.4]} scale={0.8}>
        <Chest position={[0, 0, 0]} turn={0} fill={full ? 1 : 0} />
      </group>
    </>
  );
}
