export function comboFeedback(data: Record<string, unknown>) {
  const { side, type, points } = data
  if (side !== 'A' && side !== 'B') return null
  switch (type) {
    case 'GIVE_AND_GO_COMPLETED':
      return { side, text: 'Give-and-Go!' } as const
    case 'SUPER_GOAL_SCORED':
      return { side, text: 'Tic-Tac-Toe +2' } as const
    case 'HOCKEY_GOAL_SCORED':
      if (typeof points !== 'number' || !Number.isInteger(points) || points < 1) return null
      return { side, text: `Hockey Goal +${points}` } as const
    default:
      return null
  }
}
