import dayjs from 'dayjs'
import 'dayjs/locale/zh-cn'
dayjs.locale('zh-cn')

/**
 * 日期格式化字符串
 * @param date 日期
 * @param format 格式
 * @returns 日期字符串
 */
export const formatDate = (date: Date | string, format = 'YYYY-MM-DD') => {
  const formattedDate = dayjs(date)
  return formattedDate.isValid() ? formattedDate.format(format) : ''
}

/**
 * 时间格式化字符串
 * @param time 时间
 * @param format 格式
 * @returns 时间字符串
 */
export const formatTime = (time: Date | string, format = 'HH:mm:ss') => {
  const formattedTime = dayjs(time)
  return formattedTime.isValid() ? formattedTime.format(format) : ''
}

/**
 * 日期时间格式化字符串
 * @param dateTime 日期时间
 * @param format 格式
 * @returns 日期时间字符串
 */
export const formatDateTime = (dateTime: Date | string, format = 'YYYY-MM-DD HH:mm:ss') => {
  const formattedDateTime = dayjs(dateTime)
  return formattedDateTime.isValid() ? formattedDateTime.format(format) : ''
}

/**
 * 日期字符串转对象
 * @param dateString 日期字符串
 * @param format 格式
 * @returns 日期对象
 */
export const parseDate = (dateString: string, format = 'YYYY-MM-DD') => {
  const parsedDate = dayjs(dateString, format)
  return parsedDate.isValid() ? parsedDate.toDate() : null
}

/**
 * 时间字符串转对象
 * @param timeString 时间字符串
 * @param format 格式
 * @returns 时间对象
 */
export const parseTime = (timeString: string, format = 'HH:mm:ss') => {
  const parsedTime = dayjs(timeString, format)
  return parsedTime.isValid() ? parsedTime.toDate() : null
}

/**
 * 日期时间字符串转对象
 * @param dateTimeString 日期时间字符串
 * @param format 格式
 * @returns 时间对象
 */
export const parseDateTime = (dateTimeString: string, format = 'YYYY-MM-DD HH:mm:ss') => {
  const parsedDateTime = dayjs(dateTimeString, format)
  return parsedDateTime.isValid() ? parsedDateTime.toDate() : null
}

/**
 * 将日期时间格式化为友好的相对时间（刚刚 / X 分钟前 / X 小时前 / X 天前 / MM-DD HH:mm）
 * @param dateTime 日期时间
 * @returns 相对时间文本
 */
export const formatRelativeTime = (dateTime?: Date | string | null) => {
  if (!dateTime) return ''
  const target = dayjs(dateTime)
  if (!target.isValid()) return ''
  const diffSeconds = Math.max(0, dayjs().diff(target, 'second'))
  if (diffSeconds < 60) return '刚刚'
  const diffMinutes = Math.floor(diffSeconds / 60)
  if (diffMinutes < 60) return `${diffMinutes} 分钟前`
  const diffHours = Math.floor(diffMinutes / 60)
  if (diffHours < 24) return `${diffHours} 小时前`
  const diffDays = Math.floor(diffHours / 24)
  if (diffDays < 7) return `${diffDays} 天前`
  return target.year() === dayjs().year() ? target.format('MM-DD HH:mm') : target.format('YYYY-MM-DD')
}
