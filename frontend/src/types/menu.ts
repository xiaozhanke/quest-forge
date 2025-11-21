import type { Component } from 'vue'

/**
 * 系统菜单项配置接口
 * 用于侧边栏导航结构的定义
 */
export interface MenuItem {
  /** 路由路径或唯一标识 (用于跳转和高亮) */
  index: string

  /** 菜单标题 */
  title: string

  /**
   * 菜单图标
   * 支持 Element Plus 的图标组件对象或字符串名称
   */
  icon?: string | Component

  /**
   * 子菜单列表
   * 这是一个递归类型，允许无限层级嵌套
   */
  children?: MenuItem[]

  /**
   * 是否禁用该菜单项
   * 默认为 false
   */
  disabled?: boolean

  /**
   * 是否在菜单中隐藏
   * 例如：某些详情页路由存在但不显示在侧边栏
   */
  hidden?: boolean

  /**
   * 权限角色标识
   * 拥有该角色的用户才可见，例如 ['admin', 'editor']
   */
  roles?: string[]
}
