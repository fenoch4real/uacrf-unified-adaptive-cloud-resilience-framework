import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import * as Dialog from '@radix-ui/react-dialog';
import { X, AlertCircle, CheckCircle2, Info, ChevronDown, ChevronRight, Code2 } from 'lucide-react';

export type Tone = 'emerald' | 'amber' | 'rose' | 'slate' | 'cobalt';

const PILL_STYLES: Record<Tone, string> = {
  emerald: 'bg-emerald-50 text-emerald-800 border-emerald-200',
  amber: 'bg-amber-50 text-amber-800 border-amber-200',
  rose: 'bg-rose-50 text-rose-800 border-rose-200',
  cobalt: 'bg-blue-50 text-blue-800 border-blue-200',
  slate: 'bg-slate-100 text-slate-800 border-slate-200',
};

export function Pill({
  tone = 'slate',
  children,
  className = '',
}: {
  tone?: Tone;
  children: React.ReactNode;
  className?: string;
}) {
  return (
    <span
      className={`uacrf-pill inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-xs font-semibold tracking-tight ${PILL_STYLES[tone]} ${className}`}
    >
      {children}
    </span>
  );
}

export function Card({
  children,
  className = '',
  id,
}: {
  children: React.ReactNode;
  className?: string;
  id?: string;
}) {
  return (
    <section
      id={id}
      className={`rounded-xl border border-slate-200 bg-white shadow-xs ${className}`}
    >
      {children}
    </section>
  );
}

export function PageHeader({
  eyebrow,
  title,
  subtitle,
  actions,
}: {
  eyebrow?: string;
  title: string;
  subtitle?: string;
  actions?: React.ReactNode;
}) {
  return (
    <div className="mb-6 flex flex-wrap items-start justify-between gap-4 border-b border-slate-200 pb-5">
      <div>
        {eyebrow && (
          <div className="mb-1.5 text-[11px] font-semibold tracking-wider text-emerald-700 uppercase">
            {eyebrow}
          </div>
        )}
        <h1 className="font-display text-2xl font-bold tracking-tight text-slate-950 sm:text-3xl">
          {title}
        </h1>
        {subtitle && (
          <p className="mt-1.5 max-w-3xl text-sm leading-relaxed text-slate-600">{subtitle}</p>
        )}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}

export function KpiTile({
  label,
  value,
  note,
  tone = 'slate',
  icon,
}: {
  label: string;
  value: React.ReactNode;
  note?: string;
  tone?: Tone;
  icon?: React.ReactNode;
}) {
  const accentBar: Record<Tone, string> = {
    emerald: 'border-l-emerald-500',
    amber: 'border-l-amber-500',
    rose: 'border-l-rose-500',
    cobalt: 'border-l-blue-600',
    slate: 'border-l-slate-400',
  };
  return (
    <div
      className={`rounded-xl border border-slate-200 border-l-4 ${accentBar[tone]} bg-white p-4 shadow-xs`}
    >
      <div className="flex items-center justify-between text-xs font-medium text-slate-600">
        <span>{label}</span>
        {icon && <span className="text-slate-500">{icon}</span>}
      </div>
      <div className="font-display mt-2 text-2xl font-bold text-slate-950">{value}</div>
      {note && <div className="mt-1 text-xs text-slate-600">{note}</div>}
    </div>
  );
}

export function FlashBanner({
  flash,
  onClear,
}: {
  flash: { tone: 'success' | 'error' | 'info'; message: string } | null;
  onClear: () => void;
}) {
  if (!flash) return null;
  const styles =
    flash.tone === 'error'
      ? 'border-rose-200 bg-rose-50 text-rose-900'
      : flash.tone === 'success'
        ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
        : 'border-blue-200 bg-blue-50 text-blue-900';
  const Icon =
    flash.tone === 'error' ? AlertCircle : flash.tone === 'success' ? CheckCircle2 : Info;
  return (
    <div
      role="status"
      aria-live="polite"
      className={`pointer-events-none fixed right-5 bottom-5 z-50 flex w-[calc(100vw-2.5rem)] max-w-md items-start justify-between gap-3 rounded-xl border px-4 py-3 text-sm shadow-xl backdrop-blur-sm ${styles}`}
    >
      <div className="flex min-w-0 flex-1 items-start gap-2.5">
        <Icon className="mt-0.5 h-4 w-4 shrink-0" />
        <span className="min-w-0 font-medium [overflow-wrap:anywhere]">{flash.message}</span>
      </div>
      <button
        type="button"
        onClick={onClear}
        aria-label="Dismiss notification"
        className="pointer-events-auto rounded-md p-1 opacity-70 hover:bg-black/5 hover:opacity-100"
      >
        <X className="h-4 w-4" />
      </button>
    </div>
  );
}

export function EmptyState({
  title,
  description,
  action,
}: {
  title: string;
  description: string;
  action?: React.ReactNode;
}) {
  return (
    <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-300 bg-slate-50/70 px-6 py-10 text-center">
      <div className="text-sm font-semibold text-slate-900">{title}</div>
      <p className="mt-1 max-w-lg text-xs leading-relaxed text-slate-600">{description}</p>
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}

export function SlideOverDrawer({
  open,
  onOpenChange,
  title,
  description,
  children,
}: {
  open: boolean;
  onOpenChange: (v: boolean) => void;
  title: string;
  description?: string;
  children: React.ReactNode;
}) {
  return (
    <Dialog.Root open={open} onOpenChange={onOpenChange}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 bg-slate-950/40 backdrop-blur-[1px]" />
        <Dialog.Content className="fixed inset-y-0 right-0 z-50 flex w-full max-w-lg flex-col border-l border-slate-200 bg-white shadow-2xl focus:outline-none">
          <div className="flex items-start justify-between border-b border-slate-200 px-6 py-4">
            <div>
              <Dialog.Title className="font-display text-lg font-bold text-slate-950">
                {title}
              </Dialog.Title>
              {description && (
                <Dialog.Description className="mt-1 text-xs text-slate-600">
                  {description}
                </Dialog.Description>
              )}
            </div>
            <Dialog.Close
              aria-label="Close drawer"
              className="rounded-lg p-1.5 text-slate-500 hover:bg-slate-100 hover:text-slate-900"
            >
              <X className="h-4 w-4" />
            </Dialog.Close>
          </div>
          <div className="flex-1 overflow-y-auto p-6">{children}</div>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}

export function Field({
  label,
  htmlFor,
  hint,
  children,
}: {
  label: string;
  htmlFor?: string;
  hint?: string;
  children: React.ReactNode;
}) {
  return (
    <div>
      <label htmlFor={htmlFor} className="mb-1 block text-xs font-semibold text-slate-700">
        {label}
      </label>
      {children}
      {hint && <p className="mt-1 text-[11px] text-slate-500">{hint}</p>}
    </div>
  );
}

export function ConfirmDialog({
  open,
  onOpenChange,
  title,
  description,
  confirmLabel = 'Confirm',
  danger = false,
  reasonLabel,
  reasonValue,
  onReasonChange,
  onConfirm,
}: {
  open: boolean;
  onOpenChange: (v: boolean) => void;
  title: string;
  description: string;
  confirmLabel?: string;
  danger?: boolean;
  reasonLabel?: string;
  reasonValue?: string;
  onReasonChange?: (val: string) => void;
  onConfirm: () => void | Promise<void>;
}) {
  return (
    <Dialog.Root open={open} onOpenChange={onOpenChange}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-50 bg-slate-950/50 backdrop-blur-[1px]" />
        <Dialog.Content className="fixed top-1/2 left-1/2 z-50 w-[92vw] max-w-md -translate-x-1/2 -translate-y-1/2 rounded-2xl border border-slate-200 bg-white p-6 shadow-2xl focus:outline-none">
          <Dialog.Title className="font-display text-lg font-bold text-slate-950">
            {title}
          </Dialog.Title>
          <Dialog.Description className="mt-1.5 text-xs leading-relaxed text-slate-600">
            {description}
          </Dialog.Description>
          {reasonLabel && onReasonChange && (
            <div className="mt-4">
              <label htmlFor="confirmDialogReason" className="mb-1 block text-xs font-semibold text-slate-700">
                {reasonLabel}
              </label>
              <input
                id="confirmDialogReason"
                value={reasonValue || ''}
                onChange={(e) => onReasonChange(e.target.value)}
                placeholder="Enter audit rationale..."
                className={INPUT_CLS}
              />
            </div>
          )}
          <div className="mt-5 flex justify-end gap-2">
            <Dialog.Close asChild>
              <button type="button" className={BTN_SECONDARY}>
                Cancel
              </button>
            </Dialog.Close>
            <button
              type="button"
              onClick={async () => {
                await onConfirm();
                onOpenChange(false);
              }}
              className={danger ? BTN_DANGER : BTN_PRIMARY}
            >
              {confirmLabel}
            </button>
          </div>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}

export function RawJsonToggle({
  label = 'View Signed Raw JSON Payload',
  data,
}: {
  label?: string;
  data: any;
}) {
  const [open, setOpen] = useState(false);
  return (
    <div className="mt-4 border-t border-slate-200 pt-3">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-600 hover:text-slate-950"
      >
        {open ? <ChevronDown className="h-3.5 w-3.5" /> : <ChevronRight className="h-3.5 w-3.5" />}
        <Code2 className="h-3.5 w-3.5" />
        {label}
      </button>
      {open && (
        <pre
          tabIndex={0}
          className="font-mono-code mt-2.5 max-h-96 overflow-auto rounded-xl bg-slate-950 p-4 text-[11px] text-emerald-300"
        >
          {JSON.stringify(data, null, 2)}
        </pre>
      )}
    </div>
  );
}

export function SubNavTabs({
  tabs,
  activeTo,
}: {
  tabs: Array<{ to: string; label: string }>;
  activeTo: string;
}) {
  return (
    <div className="mb-5 flex flex-wrap gap-2 border-b border-slate-200 pb-3">
      {tabs.map((tab) => {
        const active = activeTo === tab.to;
        return (
          <Link
            key={tab.to}
            to={tab.to}
            className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
              active
                ? 'bg-slate-950 text-white'
                : 'border border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
            }`}
          >
            {tab.label}
          </Link>
        );
      })}
    </div>
  );
}

export const BTN_PRIMARY =
  'inline-flex items-center justify-center gap-2 rounded-lg bg-slate-950 px-4 py-2 text-xs font-semibold text-white transition hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-50';
export const BTN_EMERALD =
  'inline-flex items-center justify-center gap-2 rounded-lg bg-emerald-700 px-4 py-2 text-xs font-semibold text-white transition hover:bg-emerald-800 disabled:cursor-not-allowed disabled:opacity-50';
export const BTN_DANGER =
  'inline-flex items-center justify-center gap-2 rounded-lg bg-rose-600 px-4 py-2 text-xs font-semibold text-white transition hover:bg-rose-700 disabled:cursor-not-allowed disabled:opacity-50';
export const BTN_SECONDARY =
  'inline-flex items-center justify-center gap-2 rounded-lg border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-800 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-50';
export const INPUT_CLS =
  'w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-950 placeholder:text-slate-400 focus:border-emerald-600 focus:outline-none focus:ring-2 focus:ring-emerald-600/20';
