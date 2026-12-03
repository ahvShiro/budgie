import { Button } from '@/components/ui/button.tsx';
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog.tsx';
import { Field, FieldGroup, FieldLabel } from '@/components/ui/field.tsx';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select.tsx';
import { parseBlobError, toastApiError } from '@/lib/apiErrors.ts';
import { downloadBlob } from '@/lib/download.ts';
import { formatMonthYear } from '@/lib/formatters.ts';
import WalletService from '@/services/WalletService.ts';
import { format, subMonths } from 'date-fns';
import { useMemo, useState } from 'react';
import { toast } from 'sonner';

const MONTHS_BACK = 12;

interface ExportReportDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  walletId: number;
  walletName: string;
}

export const ExportReportDialog = ({
  open,
  onOpenChange,
  walletId,
  walletName,
}: ExportReportDialogProps) => {
  const monthOptions = useMemo(() => {
    const now = new Date();
    return Array.from({ length: MONTHS_BACK }, (_, i) => {
      const date = subMonths(now, i);
      return { value: format(date, 'yyyy-MM'), label: formatMonthYear(date) };
    });
  }, []);

  const [month, setMonth] = useState(monthOptions[0].value);
  const [isExporting, setIsExporting] = useState(false);

  const handleOpenChange = (nextOpen: boolean) => {
    if (isExporting) return;

    onOpenChange(nextOpen);
  };

  const handleSubmit = async (e: React.SubmitEvent) => {
    e.preventDefault();
    setIsExporting(true);

    try {
      const blob = await WalletService.getMonthlyReport(walletId, month);
      downloadBlob(blob, `budgie-${walletName}-${month}.csv`);

      toast.success('Relatório exportado!');
      onOpenChange(false);
    } catch (err) {
      toastApiError(await parseBlobError(err));
    } finally {
      setIsExporting(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent>
        <form onSubmit={handleSubmit} className="flex flex-col gap-6">
          <DialogHeader>
            <DialogTitle>Exportar relatório</DialogTitle>
            <DialogDescription>
              Baixe as transações de <b>{walletName}</b> no mês escolhido em
              formato CSV.
            </DialogDescription>
          </DialogHeader>

          <FieldGroup>
            <Field>
              <FieldLabel htmlFor="month">Mês</FieldLabel>
              <Select value={month} onValueChange={setMonth}>
                <SelectTrigger id="month" className="w-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {monthOptions.map((option) => (
                    <SelectItem key={option.value} value={option.value}>
                      {option.label}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </Field>
          </FieldGroup>

          <DialogFooter>
            <DialogClose asChild>
              <Button type="button" variant="outline" disabled={isExporting}>
                Cancelar
              </Button>
            </DialogClose>
            <Button type="submit" disabled={isExporting}>
              {isExporting ? 'Exportando...' : 'Exportar CSV'}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
};
