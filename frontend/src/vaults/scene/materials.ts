import { BackSide, MeshBasicMaterial, MeshStandardMaterial, PMREMGenerator, type MeshStandardMaterialParameters, type WebGLRenderer } from 'three';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';

export const darkness = '#150e26';

function cut(color: string, more: MeshStandardMaterialParameters = {}) {
  return new MeshStandardMaterial({ color, roughness: 1, flatShading: true, envMapIntensity: 0.3, ...more });
}

const lit = {
  stone: cut('#7a70a8'),
  floor: cut('#5f5590'),
  mortar: cut('#2c2350', { envMapIntensity: 0.1 }),
  tunnel: cut('#3d3268', { envMapIntensity: 0.1, side: BackSide }),
  gold: cut('#ffc32e', { roughness: 0.42, metalness: 0.4, envMapIntensity: 0.65 }),
  mound: cut('#e09a1c', { metalness: 0.2 }),
  wood: cut('#9a5535'),
  iron: cut('#3b3560', { roughness: 0.7, metalness: 0.2 }),
  ruby: cut('#ff2f60', { roughness: 0.25, envMapIntensity: 0.9, emissive: '#5a0018' }),
  crystal: cut('#18b9bd', { roughness: 0.3, envMapIntensity: 0.45, emissive: '#067a86', emissiveIntensity: 0.7 }),
  door: cut('#2c8f9c'),
  skin: cut('#f2a47c'),
  nose: cut('#ec8468'),
  eye: cut('#1d1420'),
  beard: cut('#fff3e0'),
  tunic: cut('#1f8fae'),
  hat: cut('#ef4a3c'),
  leather: cut('#4c2c46'),
  sack: cut('#d9a066'),
};

export const materials = {
  ...lit,
  black: new MeshBasicMaterial({ color: '#0b0718' }),
  flame: new MeshBasicMaterial({ color: '#ffb22e', toneMapped: false, fog: false }),
  ember: new MeshBasicMaterial({ color: '#fff0a8', toneMapped: false, fog: false }),
  untouchedByLight: new MeshBasicMaterial({ colorWrite: false, depthWrite: false }),
};

export function reflectRoom(renderer: WebGLRenderer) {
  const generator = new PMREMGenerator(renderer);
  const reflection = generator.fromScene(new RoomEnvironment(), 0.04).texture;
  generator.dispose();
  for (const material of Object.values(lit)) {
    material.envMap = reflection;
    material.needsUpdate = true;
  }
}
