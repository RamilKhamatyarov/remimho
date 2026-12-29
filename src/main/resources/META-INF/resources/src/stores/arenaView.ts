import { ref } from 'vue'
import { createSpacePress, type ZoomPercent } from '../arenaZoom'

// Only the scale is shared between mounted arenas; pan and gesture state stay in each frame.
export const arenaPercent = ref<ZoomPercent>(100)
export const arenaSpace = createSpacePress()
