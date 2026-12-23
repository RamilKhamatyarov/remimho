import type { AiOpponentConfig } from './api/workshop'

interface AiPreset extends AiOpponentConfig {
  id: string;
  icon: string;
  name: string;
}

export const AI_PRESETS: AiPreset[] = [
  { id: 'off',        icon: '○',   name: 'Off',        enabled: false, reactionDelayMs: 240, aimError: 16,  predictionDepth: 1, aggression: 0.35 },
  { id: 'easy',       icon: 'I',   name: 'Easy',       enabled: true,  reactionDelayMs: 320, aimError: 28,  predictionDepth: 0, aggression: 0.15 },
  { id: 'normal',     icon: 'II',  name: 'Normal',     enabled: true,  reactionDelayMs: 240, aimError: 14,  predictionDepth: 1, aggression: 0.30 },
  { id: 'hard',       icon: 'III', name: 'Hard',       enabled: true,  reactionDelayMs: 90,  aimError: 4,   predictionDepth: 2, aggression: 0.60 },
  { id: 'expert',     icon: 'IV',  name: 'Expert',     enabled: true,  reactionDelayMs: 80,  aimError: 4,   predictionDepth: 2, aggression: 0.72 },
  { id: 'master',     icon: 'V',   name: 'Master',     enabled: true,  reactionDelayMs: 40,  aimError: 1.5, predictionDepth: 3, aggression: 0.88 },
  { id: 'impossible', icon: '∞',   name: 'Impossible', enabled: true,  reactionDelayMs: 0,   aimError: 0,   predictionDepth: 4, aggression: 1.00 },
  { id: 'custom',     icon: '⚙',   name: 'Custom',     enabled: true,  reactionDelayMs: 240, aimError: 16,  predictionDepth: 1, aggression: 0.35 },
];
