import { useQuery, useQueryClient } from '@tanstack/react-query';
import { dashboardService } from '../../services/dashboard.service';

export const parishCelebrationKeys = {
  all: (parishId) => ['dashboard', 'programmations', parishId],
  day: (parishId, date) => [...parishCelebrationKeys.all(parishId), 'day', date],
};

export function useParishCelebrationsForDay(parishId, date) {
  return useQuery({
    queryKey: parishCelebrationKeys.day(parishId, date),
    queryFn: ({ signal }) => dashboardService.getCelebrationsForDay(parishId, date, { signal }),
    enabled: Boolean(parishId && date),
    staleTime: 30_000,
    select: (data) => (Array.isArray(data) ? data : []),
  });
}

export function useInvalidateParishCelebrations() {
  const queryClient = useQueryClient();
  return (parishId) => queryClient.invalidateQueries({ queryKey: parishCelebrationKeys.all(parishId) });
}
