import {
  formatDate,
  formatTime,
  formatDateTime,
  parseDate,
  parseTime,
  parseDateTime,
} from '@/utils/formatter/formatDateTime'
import { formatFileSize } from '@/utils/formatter/formatFile'
import { formatEnumLabel } from '@/utils/formatter/formatEnum'

declare module '@vue/runtime-core' {
  export interface ComponentCustomProperties {
    $formatDate: typeof formatDate
    $formatTime: typeof formatTime
    $formatDateTime: typeof formatDateTime
    $parseDate: typeof parseDate
    $parseTime: typeof parseTime
    $parseDateTime: typeof parseDateTime
    $formatFileSize: typeof formatFileSize
    $formatEnumLabel: typeof formatEnumLabel
  }
}
