import { toast } from 'sonner';
import React, { useState } from 'react';
import { Modal } from '../../components/ui/Modal';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { useRead, useWrite } from '../../api/core';
import { posError, type ShiftTemplate, type ShiftRow } from '../../api/pos';
import { useAuthStore } from '../../stores/authStore';

interface OpenShiftModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSuccess?: () => void;
}

export const OpenShiftModal: React.FC<OpenShiftModalProps> = ({
  isOpen,
  onClose,
  onSuccess,
}) => {
  const list = useRead<ShiftTemplate[]>('/shift-templates', {}, isOpen);
  const save = useWrite<ShiftRow>(['/shifts'], true, () => ['/dashboard', '/reports/shifts']);
  const currentUser = useAuthStore(s => s.currentUser);
  const templates = list.data ?? [];
  const [templateId, setSelectedTemplateId] = useState('');
  const selectedTemplateId = templateId || templates[0]?.id || '';
  const [openingCash, setOpeningCash] = useState('');
  const [notes, setNotes] = useState('');
  const error = save.error || list.error;
  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault();
    const cash = Number(openingCash);
    if (!Number.isSafeInteger(cash) || cash < 0) {
      toast.error('Tiền đầu ca phải là số nguyên VND hợp lệ.');
      return;
    }
    try {
      await save.mutateAsync({path: '/shifts/open', method: 'POST',
        body: {templateId: selectedTemplateId, openingCash: cash, notes}});
      setOpeningCash('');
      setNotes('');
      save.reset();
      onSuccess?.();
      onClose();
    } catch (cause) {
      toast.error(posError(cause));
    }
  }

  return (
    <Modal isOpen={isOpen} onClose={save.isPending ? () => {} : onClose} maxWidth="md" title="Mở Ca Làm Việc Mới (Bắt Đầu Ca)">
      <form onSubmit={handleSubmit} className="space-y-4">
        <Select
          label="Chọn khung giờ ca làm việc *"
          value={selectedTemplateId}
          onChange={(e) => setSelectedTemplateId(e.target.value)}
        >
          {templates.map((tpl) => (
            <option key={tpl.id} value={tpl.id}>
              {tpl.name} {tpl.overnight ? '(Qua đêm)' : ''}
            </option>
          ))}
        </Select>

        <Input label="Nhân viên thu ngân nhận ca" value={currentUser?.fullName || ''} readOnly />

        <Input
          label="Tiền mặt đầu ca trong két (VND) *"
          type="number" min={0} step={1} required
          value={openingCash}
          onChange={(e) => setOpeningCash(e.target.value)}
          placeholder="1500000"
          helperText="Số tiền mặt ban đầu để thối tiền cho khách"
        />

        <div>
          <label className="block text-xs font-medium text-secondary mb-1.5">Ghi chú mở ca</label>
          <textarea
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            className="w-full bg-field border border-line-strong/80 rounded-lg p-2.5 text-xs text-content placeholder-muted focus:outline-none focus:border-emerald-500"
            rows={2}
          />
        </div>

        {error && <p className="text-xs text-danger font-medium">{posError(error)}</p>}

        <div className="flex items-center justify-end gap-2 pt-2 border-t border-line">
          <Button variant="secondary" type="button" onClick={onClose}>
            Hủy Bỏ
          </Button>
          <Button variant="emerald" type="submit" disabled={!selectedTemplateId || save.isPending || !list.isSuccess}>
            Xác Nhận Mở Ca
          </Button>
        </div>
      </form>
    </Modal>
  );
};

