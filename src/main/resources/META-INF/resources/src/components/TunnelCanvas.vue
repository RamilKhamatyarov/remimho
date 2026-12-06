<template>
  <section class="tunnel">
    <div class="tunnel-stage">
      <canvas ref="canvas" width="800" height="600" aria-label="Tunnel arena" @pointermove="move" />
      <div v-if="!connected || !state" class="tunnel-wait" role="status">Waiting for tunnel</div>
    </div>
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

const props = defineProps<{ state: TunnelViewState | null; connected: boolean; side: 'A' | 'B' }>()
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

function move(event: PointerEvent) {
  const surface = canvas.value, state = props.state
  if (!surface || !props.connected || !state || state.replay) return
  if (event.timeStamp - lastTargetAt < 12) return
  lastTargetAt = event.timeStamp
  const bounds = surface.getBoundingClientRect()
  if (!bounds.width || !bounds.height) return
  const view = projection(surface.width, surface.height, world(state.geometry.width), world(state.geometry.height))
  const next = view.target(
    (event.clientX - bounds.left) * surface.width / bounds.width,
    (event.clientY - bounds.top) * surface.height / bounds.height,
  )
  emit('target', next)
  target.value = next
}
</script>

<style scoped>
.tunnel { width: min(100%, 800px); }
.tunnel-stage { position: relative; background: #14181d; }
.tunnel-stage canvas { width: 100%; aspect-ratio: 4 / 3; cursor: crosshair; }
.tunnel-wait { position: absolute; inset: 0; display: grid; place-items: center; }
.tunnel-controls { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; padding: 10px 0; }
.tunnel-controls button { display: inline-flex; align-items: center; gap: 6px; padding: 8px 12px; }
.side-a { color: #4ecca3; }
.side-b { color: #ffae70; }
</style>
