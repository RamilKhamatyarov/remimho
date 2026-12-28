<template>
  <section class="tunnel">
    <ArenaFrame :view-epoch="viewEpoch">
      <template #default="{ logicalPoint }">
        <canvas ref="canvas" width="800" height="600" aria-label="Tunnel arena" @pointermove="move($event, logicalPoint)" />
      </template>
      <template #overlay>
        <div v-if="!connected || !state" class="tunnel-wait" role="status">Waiting for tunnel</div>
      </template>
    </ArenaFrame>
    <div v-if="state" class="tunnel-controls">
      <strong><span class="side-a">{{ state.motion.scoreA }}</span> : <span class="side-b">{{ state.motion.scoreB }}</span></strong>
      <span>{{ state.replay ? 'Replay' : 'Side ' + side }}</span>
      <span v-if="state.motion.readyToServe">Ready to serve</span>
      <button v-if="!state.replay" @click="emit('serve')" :disabled="!connected || !state.motion.readyToServe">Serve</button>
      <button v-if="!state.replay" @click="emit('reset')" :disabled="!connected" title="Reset tunnel match" aria-label="Reset tunnel match">
        <RotateCcw :size="17" />
      </button>
      <button v-if="!state.replay" @click="emit('replay')" :disabled="!connected"><Play :size="17" /> Replay</button>
      <button v-else @click="emit('live')" :disabled="!connected">Go live</button>
    </div>
  </section>
</template>

<script setup lang="ts">
import { Play, RotateCcw } from '@lucide/vue'
import { ref, watch, watchEffect } from 'vue'
import type { TunnelViewState } from '../proto/tunnel_state'
import { drawTunnel } from '../tunnel/draw'
import type { TunnelTarget } from '../tunnel/draw'
import { projection, world } from '../tunnel/projection'
import type { ArenaPoint } from '../arenaZoom'
import ArenaFrame from './ArenaFrame.vue'

const props = defineProps<{ state: TunnelViewState | null; connected: boolean; side: 'A' | 'B'; viewEpoch: number }>()
const emit = defineEmits<{
  target: [position: TunnelTarget]
  serve: []
  reset: []
  replay: []
  live: []
}>()
const canvas = ref<HTMLCanvasElement>()
const target = ref<TunnelTarget | null>(null)
let lastTargetAt = -Infinity

watch(() => [props.connected, props.state?.replay], () => { target.value = null })

watchEffect(() => {
  const ctx = canvas.value?.getContext('2d')
  if (ctx && props.state) drawTunnel(ctx, props.state, props.side, target.value)
})

function move(event: PointerEvent, logicalPoint: ArenaPoint) {
  const surface = canvas.value, state = props.state
  if (!surface || !props.connected || !state || state.replay) return
  const point = logicalPoint(event, surface, surface.width, surface.height)
  if (!point || event.timeStamp - lastTargetAt < 12) return
  lastTargetAt = event.timeStamp
  const view = projection(surface.width, surface.height, world(state.geometry.width), world(state.geometry.height))
  const next = view.target(point.x, point.y)
  emit('target', next)
  target.value = next
}
</script>

<style scoped>
.tunnel { width: min(100%, 800px); }
.tunnel canvas { cursor: crosshair; }
.tunnel-wait { position: absolute; inset: 0; display: grid; place-items: center; pointer-events: none; }
.tunnel-controls { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; padding: 10px 0; }
.tunnel-controls button { display: inline-flex; align-items: center; gap: 6px; padding: 8px 12px; }
.side-a { color: #4ecca3; }
.side-b { color: #ffae70; }
</style>
