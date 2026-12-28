import { addDays } from './celebrationSlots';

const MONTH = /^\d{4}-(0[1-9]|1[0-2])$/;
export const isMonth = (value) => MONTH.test(value || '');
export const nextMonth = (month) => addDays(`${month}-28`, 7).slice(0, 7);
export const previousMonth = (month) => addDays(`${month}-01`, -1).slice(0, 7);
export const lastDay = (month) => addDays(`${nextMonth(month)}-01`, -1);
