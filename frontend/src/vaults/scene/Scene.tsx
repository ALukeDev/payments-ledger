import { Canvas, useFrame, useThree } from '@react-three/fiber';
import { useEffect, useRef, useState } from 'react';
import { ACESFilmicToneMapping, PCFShadowMap, type PerspectiveCamera } from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { createQualityJudge, type Quality } from '../quality';
import { prefersReducedMotion } from '../support';
import { doorGap, doorX, Hall } from './Hall';
import { darkness, reflectRoom } from './materials';
import { Vault } from './Vault';

export const enteringTime = 1_400;
const beforeLights = -1;
let lastQuality: Quality = 'full';

type Props = {
  accounts: number;
  balance: number | null;
  carried: number | null;
  pointed: number | null;
  entering: number | null;
  along: number;
  onPoint: (door: number | null) => void;
  onChoose: (door: number) => void;
  onGone: () => void;
};

export function Scene({ accounts, balance, carried, pointed, entering, along, onPoint, onChoose, onGone }: Props) {
  const inVault = balance !== null;
  const [quality, setQuality] = useState(lastQuality);
  const shadows = quality !== 'no-shadows';
  return (
    <Canvas
      aria-hidden="true"
      frameloop="demand"
      dpr={quality === 'full' ? [1, window.innerWidth < 700 ? 1.5 : 2] : 1}
      shadows={{ type: PCFShadowMap }}
      gl={{ antialias: true, toneMapping: ACESFilmicToneMapping, toneMappingExposure: 1.15 }}
      onCreated={({ gl }) => reflectRoom(gl)}
      style={{ cursor: inVault ? 'grab' : pointed === null ? 'default' : 'pointer' }}
    >
      <color attach="background" args={[darkness]} />
      <fog attach="fog" args={['#1d1436', inVault ? 12 : 17, inVault ? 30 : 36]} />
      <hemisphereLight args={['#93a0ff', '#2a1838', 1.15]} />
      <group dispose={null}>
        <Hall accounts={accounts} pointed={pointed} entering={entering} active={!inVault} shadows={shadows} onPoint={onPoint} onChoose={onChoose} />
        <Vault balance={balance ?? 0} carried={carried} active={inVault} shadows={shadows} onGone={onGone} />
      </group>
      <FrameTimes onChange={setQuality} />
      {inVault ? <VaultCamera /> : <HallCamera doors={accounts + 1} entering={entering} along={along} />}
    </Canvas>
  );
}

function FrameTimes({ onChange }: { onChange: (quality: Quality) => void }) {
  const [judge] = useState(() => createQualityJudge(lastQuality));
  useFrame((_, elapsed) => {
    const quality = judge(elapsed);
    if (quality !== lastQuality) {
      lastQuality = quality;
      onChange(quality);
    }
  });
  return null;
}

function useNarrowness() {
  const camera = useThree((state) => state.camera) as PerspectiveCamera;
  const { width, height } = useThree((state) => state.size);
  const narrowness = Math.max(0, 1.25 - width / height);
  useEffect(() => {
    camera.fov = 38 + narrowness * 20;
    camera.updateProjectionMatrix();
  }, [camera, narrowness]);
  return narrowness;
}

function HallCamera({ doors, entering, along }: { doors: number; entering: number | null; along: number }) {
  const narrowness = useNarrowness();
  const invalidate = useThree((state) => state.invalidate);
  const x = useRef<number | null>(null);
  const walked = useRef(0);
  const inView = narrowness > 0 ? 3 : 4;
  const range = Math.max(0, ((doors - inView) * doorGap) / 2);
  const goal = (along * 2 - 1) * range;
  useEffect(() => {
    walked.current = 0;
    invalidate();
  }, [entering, goal, narrowness, invalidate]);

  useFrame(({ camera }, elapsed) => {
    const still = prefersReducedMotion();
    const time = Math.min(elapsed, 0.05);
    const distance = 9.8 + narrowness * 6;
    x.current = x.current === null || still || Math.abs(goal - x.current) < 0.005 ? goal : x.current + (goal - x.current) * Math.min(1, time * 8);
    if (entering !== null && !still) {
      walked.current = Math.min(1, walked.current + (time * 1_000) / enteringTime);
    }
    const walk = smooth(walked.current);
    const sideways = smooth(Math.min(1, walked.current * 1.4));
    const door = entering === null ? x.current : doorX(entering, doors);
    const across = x.current + (door - x.current) * sideways;
    camera.position.set(across, 2.9 - 1.2 * walk, distance + (-1.2 - distance) * walk * walk);
    camera.lookAt(across, 1.95 - 0.5 * walk, -5);
    if (x.current !== goal || (entering !== null && walked.current < 1 && !still)) {
      invalidate();
    }
  }, beforeLights);
  return null;
}

const smooth = (time: number) => time * time * (3 - 2 * time);

function VaultCamera() {
  const narrowness = useNarrowness();
  const camera = useThree((state) => state.camera);
  const canvas = useThree((state) => state.gl.domElement);
  const invalidate = useThree((state) => state.invalidate);
  useEffect(() => {
    camera.position.set(0, 3.7, 10.2 + narrowness * 1.5);
    const controls = new OrbitControls(camera, canvas);
    canvas.style.touchAction = 'pan-y';
    controls.enablePan = false;
    controls.enableZoom = false;
    controls.minAzimuthAngle = -0.5;
    controls.maxAzimuthAngle = 0.5;
    controls.minPolarAngle = 1.05;
    controls.maxPolarAngle = 1.5;
    controls.target.set(0.1, 1.4, -0.6);
    const draw = () => invalidate();
    controls.addEventListener('change', draw);
    controls.update();
    invalidate();
    return () => controls.dispose();
  }, [camera, canvas, invalidate, narrowness]);
  return null;
}
