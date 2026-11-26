import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { ExceptionDay, Schedule, Window } from './installation';

export const days = {
  MONDAY: 'Segunda-feira', TUESDAY: 'Terça-feira', WEDNESDAY: 'Quarta-feira', THURSDAY: 'Quinta-feira',
  FRIDAY: 'Sexta-feira', SATURDAY: 'Sábado', SUNDAY: 'Domingo',
};

@Component({
  selector: 'em-schedule-form',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './schedule-form.html',
})
export class ScheduleForm {
  readonly initial = input<Schedule | null>(null);
  readonly busy = input(false);
  readonly save = output<Schedule | null>();
  readonly cancel = output();
  protected readonly dayOptions = Object.entries(days);
  protected readonly weekly = signal<Window[]>([]);
  protected readonly exceptions = signal<ExceptionDay[]>([]);

  ngOnInit(): void {
    const schedule = this.initial();
    if (schedule) {
      this.weekly.set(schedule.weekly.map((row) => ({ ...row, opensAt: row.opensAt.slice(0, 5), closesAt: row.closesAt.slice(0, 5) })));
      this.exceptions.set(schedule.exceptions.map((row) => ({ ...row, opensAt: row.opensAt?.slice(0, 5) ?? null, closesAt: row.closesAt?.slice(0, 5) ?? null })));
    }
  }

  protected addWindow(): void {
    this.weekly.update((items) => [...items, { day: 'MONDAY', opensAt: '', closesAt: '' }]);
  }

  protected addException(): void {
    this.exceptions.update((items) => [...items, { date: '', closed: true, opensAt: null, closesAt: null }]);
  }

  protected updateWindow(index: number, patch: Partial<Window>): void {
    this.weekly.update((items) => items.map((value, i) => i === index ? { ...value, ...patch } : value));
  }

  protected updateException(index: number, patch: Partial<ExceptionDay>): void {
    this.exceptions.update((items) => items.map((value, i) => i === index ? { ...value, ...patch } : value));
  }

  protected removeWindow(index: number): void {
    this.weekly.update((items) => items.filter((_, i) => i !== index));
  }

  protected removeException(index: number): void {
    this.exceptions.update((items) => items.filter((_, i) => i !== index));
  }

  protected submit(event: SubmitEvent): void {
    event.preventDefault();
    this.save.emit({ weekly: this.weekly(), exceptions: this.exceptions() });
  }
}
