import { Canvas, useFrame, useLoader, useThree } from '@react-three/fiber';
import { useEffect, useMemo, useRef } from 'react';
import { type Group, type Mesh, type MeshStandardMaterial, PMREMGenerator, SRGBColorSpace, TextureLoader } from 'three';
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
import beach from '../assets/shoe/beach.webp';
import midnight from '../assets/shoe/midnight.webp';
import model from '../assets/shoe/shoe.glb?url';
import street from '../assets/shoe/street.webp';
import type { ShoeVersion } from '../lib/boxes.ts';

// The versions share everything except this one image, so a page downloads only the one it shows.
const COLOURS: Record<ShoeVersion, string> = { midnight, beach, street };

const FLOOR = -0.514;
/** Side on with the toe to the right, like the drawing that it replaces */
const START_ANGLE = -0.4;
const TURN_SPEED = 0.35;
/** Radians per pixel, so that a drag across the shoe turns it about once around */
const DRAG = 0.012;

interface Props {
  version: ShoeVersion;
  turning: boolean;
  onReady: () => void;
  /** The graphics driver crashed or took the memory back. The canvas would stay empty. */
  onLost: () => void;
}

/** A shoe that turns and can be dragged. Loaded on demand, because three.js is larger than the rest of the website. */
export default function Shoe3D(props: Props) {
  return (
    // "demand" draws only when something moves, so a still shoe costs no battery. "percentage" keeps the shadow hard, without jagged edges.
    <Canvas frameloop="demand" shadows="percentage" dpr={[1, 2]} camera={{ position: [0, 0.75, 3.35], fov: 33 }}>
      <Scene {...props} />
    </Canvas>
  );
}

function Scene({ version, turning, onReady, onLost }: Props) {
  const { gl, scene, invalidate } = useThree();
  const shoe = useRef<Group>(null);
  const motion = useRef({
    // One fast turn as an entrance, which then settles into the slow one
    speed: turning ? 5 : 0, dragging: false, x: 0,
  });
  const gltf = useLoader(GLTFLoader, model);
  const colours = useLoader(TextureLoader, COLOURS[version]);

  const { geometry, material, scale } = useMemo(() => {
    const mesh = gltf.scene.getObjectByName('Shoe') as Mesh;
    const own = (mesh.material as MeshStandardMaterial).clone();
    // The image belongs to a glTF model, which counts its rows from the top.
    colours.flipY = false;
    colours.colorSpace = SRGBColorSpace;
    colours.needsUpdate = true;
    own.map = colours;
    return { geometry: mesh.geometry, material: own, scale: mesh.scale };
  }, [gltf, colours]);
  useEffect(() => () => material.dispose(), [material]);

  // Something for the material to reflect. Generated, so there is no image to download.
  useEffect(() => {
    const generator = new PMREMGenerator(gl);
    const room = new RoomEnvironment();
    const reflections = generator.fromScene(room, 0.04);
    scene.environment = reflections.texture;
    scene.environmentIntensity = 0.75;
    invalidate();
    return () => {
      scene.environment = null;
      reflections.dispose();
      room.dispose();
      generator.dispose();
    };
  }, [gl, scene, invalidate]);

  // This component suspends while it loads, so its first effect means that everything is there.
  useEffect(() => onReady(), [onReady]);
  useEffect(() => {
    const canvas = gl.domElement;
    canvas.addEventListener('webglcontextlost', onLost);
    return () => canvas.removeEventListener('webglcontextlost', onLost);
  }, [gl, onLost]);
  useEffect(() => invalidate(), [turning, material, invalidate]);

  useEffect(() => {
    const canvas = gl.domElement;
    const state = motion.current;
    const down = (event: PointerEvent) => {
      state.dragging = true;
      state.x = event.clientX;
      canvas.setPointerCapture(event.pointerId);
    };
    const move = (event: PointerEvent) => {
      if (!state.dragging || !shoe.current) return;
      const step = (event.clientX - state.x) * DRAG;
      state.x = event.clientX;
      state.speed = step * 60;
      shoe.current.rotation.y += step;
      invalidate();
    };
    const up = () => {
      state.dragging = false;
      invalidate();
    };
    canvas.addEventListener('pointerdown', down);
    canvas.addEventListener('pointermove', move);
    canvas.addEventListener('pointerup', up);
    canvas.addEventListener('pointercancel', up);
    return () => {
      canvas.removeEventListener('pointerdown', down);
      canvas.removeEventListener('pointermove', move);
      canvas.removeEventListener('pointerup', up);
      canvas.removeEventListener('pointercancel', up);
    };
  }, [gl, invalidate]);

  useFrame((_, elapsed) => {
    const state = motion.current;
    if (state.dragging || !shoe.current) return;
    // After a pause the first frame would otherwise jump ahead.
    const delta = Math.min(elapsed, 0.05);
    const target = turning ? TURN_SPEED : 0;
    state.speed = target + (state.speed - target) * Math.exp(-2.2 * delta);
    if (!turning && Math.abs(state.speed) < 0.01) {
      state.speed = 0;
      return;
    }
    shoe.current.rotation.y += state.speed * delta;
    invalidate();
  });

  return (
    <>
      {/* Behind and to the left, so that the shadow falls down and to the right, like those of the cards */}
      <directionalLight
        position={[-1.2, 3.8, -0.8]} intensity={1.6} castShadow shadow-mapSize={[2048, 2048]} shadow-bias={-0.001}
        shadow-camera-near={1} shadow-camera-far={9} shadow-camera-left={-1.5} shadow-camera-right={1.5} shadow-camera-top={1.5} shadow-camera-bottom={-1.5}
      />
      <directionalLight position={[2, 2.5, 4]} intensity={2.2} />
      <group ref={shoe} rotation-y={START_ANGLE}>
        <mesh geometry={geometry} material={material} scale={scale} castShadow />
      </group>
      <mesh rotation-x={-Math.PI / 2} position-y={FLOOR} receiveShadow>
        <planeGeometry args={[12, 12]} />
        <shadowMaterial opacity={1} />
      </mesh>
    </>
  );
}
