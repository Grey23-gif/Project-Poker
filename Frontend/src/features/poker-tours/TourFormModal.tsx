import { tourError, useTournamentWrite, type Config, type TemplateDetail } from '../../api/tournaments';
import React, { useState } from 'react';
import { Modal } from '../../components/ui/Modal';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { BlindStructureEditor } from './BlindStructureEditor';
import { BlindStructureConfig } from '../../types/tournament';
import type { TournamentTemplate } from '../../types/tournamentTemplate';
import { Select } from '../../components/ui/Select';
import { PrizeDistributionEditor } from './PrizeDistributionEditor';
import type { TournamentPrizeConfiguration } from '../../types/tournamentPrizes';
import { legacyPrizeConfiguration, validatePrizeConfiguration } from '../../utils/tournamentPrizes';

import { clockStageName } from '../../utils/tournamentRegistration';

interface TourFormModalProps {
  isOpen: boolean;
  onClose: () => void;
  tourToEdit?: TournamentTemplate | null;
}

export const TourFormModal: React.FC<TourFormModalProps> = ({
  isOpen,
  onClose,
  tourToEdit,
}) => {

  const [name, setName] = useState(tourToEdit?.name ?? '');
  const [description, setDescription] = useState(tourToEdit?.description ?? '');
  const [startingChips, setStartingChips] = useState(String(tourToEdit?.startingChips ?? 20000));
  const [maxPlayers, setMaxPlayers] = useState(String(tourToEdit?.maxPlayers ?? 24));
  const [registrationEndStageId, setRegistrationEndStageId] = useState(tourToEdit?.buyInCloseBreakId ?? '');
  const write = useTournamentWrite<TemplateDetail>();
  const [backgroundUrl,setBackgroundUrl] = useState(tourToEdit?.tourBackground?.source==='url'?tourToEdit.tourBackground.url:'');
  const [buyInPoints,setBuyInPoints]=useState(String(tourToEdit?.buyInPoints ?? 0));
  const [rebuyLimit,setRebuyLimit]=useState(String(tourToEdit?.rebuyLimit ?? 0));
  const [overlay,setOverlay] = useState(String(tourToEdit?.tourBackground?.overlay ?? 60));
  const saving = write.isPending;
  const [prizeConfiguration, setPrizeConfiguration] = useState<TournamentPrizeConfiguration>(() => tourToEdit?.prizeConfiguration ?? ({ ...legacyPrizeConfiguration(), guaranteedPoints: 65, entriesThreshold: 30 }));
  const prizeErrors = validatePrizeConfiguration(prizeConfiguration);


  const [structure, setStructure] = useState<BlindStructureConfig>(tourToEdit?.structure ?? {
    preBreakDurationMinutes: 20,
    postBreakDurationMinutes: 15,
    initialSmallBlind: 100,
    initialBigBlind: 100,
    stages: [
      { id: 'stg-1', stageType: 'LEVEL', levelNumber: 1, smallBlind: 100, bigBlind: 100, ante: 0, durationMinutes: 20, name: 'Level 1' },
      { id: 'stg-2', stageType: 'LEVEL', levelNumber: 2, smallBlind: 100, bigBlind: 200, ante: 200, durationMinutes: 20, name: 'Level 2' },
      { id: 'stg-3', stageType: 'LEVEL', levelNumber: 3, smallBlind: 200, bigBlind: 400, ante: 400, durationMinutes: 20, name: 'Level 3' },
      { id: 'stg-brk-1', stageType: 'BREAK', durationMinutes: 10, name: 'Break 1 - Break 10 Phút' },
      { id: 'stg-4', stageType: 'LEVEL', levelNumber: 4, smallBlind: 300, bigBlind: 600, ante: 600, durationMinutes: 15, name: 'Level 4' },
      { id: 'stg-5', stageType: 'LEVEL', levelNumber: 5, smallBlind: 400, bigBlind: 800, ante: 800, durationMinutes: 15, name: 'Level 5' },
      { id: 'stg-6', stageType: 'LEVEL', levelNumber: 6, smallBlind: 500, bigBlind: 1000, ante: 1000, durationMinutes: 15, name: 'Level 6' },
      { id: 'stg-brk-2', stageType: 'BREAK', durationMinutes: 15, name: 'Break 2 - Break 15 Phút' },
      { id: 'stg-7', stageType: 'LEVEL', levelNumber: 7, smallBlind: 600, bigBlind: 1200, ante: 1200, durationMinutes: 15, name: 'Level 7' },
      { id: 'stg-8', stageType: 'LEVEL', levelNumber: 8, smallBlind: 800, bigBlind: 1600, ante: 1600, durationMinutes: 15, name: 'Level 8' },
      { id: 'stg-9', stageType: 'LEVEL', levelNumber: 9, smallBlind: 1000, bigBlind: 2000, ante: 2000, durationMinutes: 15, name: 'Level 9' },
    ],
  });

  const [error, setError] = useState('');


  async function handleSubmit(event:React.FormEvent) {
    event.preventDefault();
    setError('');
    const configuration:Config = {maxPlayers:Number(maxPlayers),description,buyInPoints:Number(buyInPoints),
      structure:{startingChips:Number(startingChips),rebuyLimit:Number(rebuyLimit),lateRegistrationLevel:tourToEdit?.lateRegistrationLevel,buyInCloseBreakId:registrationEndStageId || undefined,
        registrationEndStageId:tourToEdit?.buyInCloseBreakId ? undefined : tourToEdit?.registrationEndStageId,
        stages:structure.stages.map(stage=>({id:stage.id,stageType:stage.stageType,level:stage.stageType==='LEVEL'?stage.levelNumber:undefined,
          durationMinutes:stage.durationMinutes,smallBlind:stage.smallBlind,bigBlind:stage.bigBlind,ante:stage.ante,label:stage.name}))},
      prizeConfiguration:{...prizeConfiguration,positions:prizeConfiguration.positions.map((position,index)=>({...position,place:index+1}))},
      background:{imageUrl:backgroundUrl || undefined,overlayOpacity:Number(overlay)}};
    try {
      await write.mutateAsync({path:'/tournament-templates'+(tourToEdit?'/'+tourToEdit.id:''),
        method:tourToEdit?'PATCH':'POST',body:{name:name.trim(),configuration}});
      onClose();
    } catch (cause) {setError(tourError(cause));}
  }

  return (
    <Modal
      isOpen={isOpen}
      onClose={() => { if (!saving) onClose(); }}
      maxWidth="4xl"
      title={tourToEdit ? 'Chỉnh sửa mẫu giải' : 'Tạo mẫu giải đấu'}
    >
      <form onSubmit={handleSubmit} className="space-y-5" aria-busy={saving}>
        <fieldset disabled={saving} className="min-w-0 space-y-5">
        {/* Basic Tour Information */}
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-[var(--component-gap)]">
          <Input
            label="Tên giải đấu *" required maxLength={150}
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder="ROYAL POKER CUP #15..."
          />


        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-[var(--component-gap)]">
          <Input
            label="Starting Stack *" required min={1} max={100000000}
            type="number"
            value={startingChips}
            onChange={(e) => setStartingChips(e.target.value)}
            placeholder="20000"
          />

          <Input
            label="Số người chơi tối đa" required min={2} max={2000}
            type="number"
            value={maxPlayers}
            onChange={(e) => setMaxPlayers(e.target.value)}
            placeholder="24"
          />
        </div>

        <Input
          label="Mô tả & thể lệ giải đấu"
          value={description}
          onChange={(e) => setDescription(e.target.value)}
          placeholder="Mô tả thể thức Deepstack, thời gian đăng ký muộn..."
        />

        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <Input label="URL ảnh nền giải và đồng hồ" value={backgroundUrl} maxLength={500} onChange={e=>setBackgroundUrl(e.target.value)}/>
          <Input label="Độ tối ảnh nền (%)" type="number" min={0} max={95} value={overlay} onChange={e=>setOverlay(e.target.value)}/>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Input label="Điểm Buy-in (PTS)" type="number" min={0} step="0.01" value={buyInPoints} onChange={e=>setBuyInPoints(e.target.value)}/>
          <Input label="Giới hạn Re-entry" type="number" min={0} step={1} value={rebuyLimit} onChange={e=>setRebuyLimit(e.target.value)}/>
        </div>
        {/* Blind Structure Section */}
        <div className="pt-2 border-t border-line space-y-2">
          <h4 className="text-sm font-semibold text-content flex items-center gap-2">
            Cấu trúc cược và Break
          </h4>
          <BlindStructureEditor value={structure} onChange={setStructure} />
          <Select label="Tự động đóng Buy-in sau Break" value={registrationEndStageId} onChange={(event) => setRegistrationEndStageId(event.target.value)}
            helperText="Buy-in tự đóng khi Break được chọn kết thúc, không cần bấm nút trên Clock. Thay đổi mẫu áp dụng cho phiên mới.">
            <option value="">Không tự động đóng</option>
            {registrationEndStageId && !structure.stages.some((stage) => stage.id === registrationEndStageId && stage.stageType === 'BREAK') && <option value={registrationEndStageId}>Break đã bị xóa — chọn lại</option>}
            {structure.stages.filter((stage) => stage.stageType === 'BREAK').map((stage) => <option key={stage.id} value={stage.id}>{clockStageName(stage, structure.stages)}</option>)}
          </Select>
        </div>

        <PrizeDistributionEditor value={prizeConfiguration} onChange={setPrizeConfiguration} />

        {error && <p role="alert" className="text-sm text-danger font-medium">{error}</p>}

        <div className="flex items-center justify-end gap-3 pt-3 border-t border-line">
          <Button variant="secondary" type="button" onClick={onClose}>
            Hủy Bỏ
          </Button>
          <Button variant="gold" type="submit" isLoading={saving} disabled={Object.keys(prizeErrors).length > 0}>
            {tourToEdit ? 'Lưu Thay Đổi' : 'Tạo mẫu giải'}
          </Button>
        </div>
        </fieldset>
      </form>
    </Modal>
  );
};

