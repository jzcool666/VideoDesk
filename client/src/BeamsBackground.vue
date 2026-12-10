<template>
  <div class="beams-background" :class="{'is-focused': focused}" aria-hidden="true">
    <canvas ref="canvas"></canvas><div class="beams-veil"></div>
  </div>
</template>
<script setup>
// 首页背景由 canvas 逐帧绘制。
// 对照 resize、animate 和卸载逻辑理解组件如何跟随页面尺寸并释放动画资源。
import {onMounted, onUnmounted, ref} from 'vue';

defineProps({focused: Boolean});
const canvas = ref(null);
let context, motion, frame = 0, width = 0, height = 0, rays = [], last = 0, time = 0;
const random = (min, max) => min + Math.random() * (max - min);
function createRay() {
  return {
    x:random(-.15,1.15), y:random(-.15,1.15),
    width:random(55,140), length:random(1.3,2.1), bend:random(.15,.38),
    angle:random(0,Math.PI*2), phase:random(0,Math.PI*2), phase2:random(0,Math.PI*2),
    speed:random(.07,.16)*(Math.random()<.5?-1:1),
    opacity:random(.18,.34)
  };
}
function resize() {
  if (!canvas.value || !context) return;
  width = window.innerWidth; height = window.innerHeight;
  // Soft beams need no high-DPI detail. Bound the backing buffer and render at 30 fps.
  const scale = Math.min(.75, 1100/width, 800/height);
  canvas.value.width = Math.round(width*scale); canvas.value.height = Math.round(height*scale);
  context.setTransform(scale,0,0,scale,0,0);
  rays = Array.from({length:width<600?8:12},createRay);
  draw();
}
function draw() {
  if (!context) return;
  context.clearRect(0,0,width,height);
  rays.forEach(ray => {
    // Independent, continuous curves drift and turn without wrapping or abrupt resets.
    const phase=time*ray.speed, size=Math.min(width,height);
    const length=Math.max(width,height)*ray.length, bend=size*ray.bend;
    const x=width*(ray.x+Math.sin(phase*.7+ray.phase)*.24);
    const y=height*(ray.y+Math.cos(phase*.9+ray.phase2)*.24);
    const angle=ray.angle+Math.sin(phase*.45+ray.phase)*.65;
    const opacity=ray.opacity*(.75+Math.sin(phase+ray.phase2)*.25);
    context.save(); context.translate(x,y); context.rotate(angle);
    const gradient=context.createLinearGradient(0,-length/2,0,length/2);
    for (const [offset, strength] of [[0,0],[.2,.45],[.5,1],[.8,.45],[1,0]])
      gradient.addColorStop(offset,`rgba(255,255,255,${opacity*strength})`);
    context.strokeStyle=gradient; context.lineWidth=ray.width*(.8+Math.sin(phase*.6)*.2);
    context.lineCap='round'; context.lineJoin='round'; context.beginPath();
    for (let i=0;i<=28;i++) {
      const progress=i/28;
      const offset=Math.sin(progress*5+phase+ray.phase)*bend
        +Math.sin(progress*8-phase*.6+ray.phase2)*bend*.35;
      if (i===0) context.moveTo(offset,(progress-.5)*length);
      else context.lineTo(offset,(progress-.5)*length);
    }
    context.stroke(); context.restore();
  });
}
function animate(now) {
  if (now-last>=1000/30) {time+=Math.min((now-last)/1000,.1);draw();last=now;}
  frame=requestAnimationFrame(animate);
}
function syncAnimation() {
  cancelAnimationFrame(frame); frame=0; last=performance.now();
  if (!document.hidden && !motion?.matches) frame=requestAnimationFrame(animate);
  else draw();
}
onMounted(() => {
  context=canvas.value.getContext('2d'); if (!context) return;
  motion=window.matchMedia('(prefers-reduced-motion: reduce)'); resize(); syncAnimation();
  window.addEventListener('resize',resize); document.addEventListener('visibilitychange',syncAnimation);
  motion.addEventListener('change',syncAnimation);
});
onUnmounted(() => {
  cancelAnimationFrame(frame); window.removeEventListener('resize',resize);
  document.removeEventListener('visibilitychange',syncAnimation); motion?.removeEventListener('change',syncAnimation);
});
</script>
