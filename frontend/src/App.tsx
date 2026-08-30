import { Activity, LayoutDashboard, Server, Shield, Settings } from 'lucide-react'
import { NavLink, Route, Routes } from 'react-router-dom'
import { DashboardPage } from './pages/DashboardPage'

const navItems = [
  { to: '/', label: '工作台', icon: LayoutDashboard },
  { to: '/projects', label: '项目', icon: Activity },
  { to: '/servers', label: '服务器', icon: Server },
  { to: '/iam', label: '权限', icon: Shield },
  { to: '/system', label: '系统', icon: Settings },
] as const

function PlaceholderPage({ title }: { title: string }) {
  return (
    <section className="page-shell">
      <h1>{title}</h1>
      <p>模块骨架已建立，后续在此基础上继续补业务页面。</p>
    </section>
  )
}

export function App() {
  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="brand">Nexora</div>
        <nav className="nav">
          {navItems.map((item) => {
            const Icon = item.icon
            return (
              <NavLink
                key={item.to}
                to={item.to}
                className={({ isActive }) => `nav-item${isActive ? ' active' : ''}`}
                end={item.to === '/'}
              >
                <Icon size={16} />
                <span>{item.label}</span>
              </NavLink>
            )
          })}
        </nav>
      </aside>
      <main className="main">
        <Routes>
          <Route path="/" element={<DashboardPage />} />
          <Route path="/projects" element={<PlaceholderPage title="项目模块" />} />
          <Route path="/servers" element={<PlaceholderPage title="服务器模块" />} />
          <Route path="/iam" element={<PlaceholderPage title="权限模块" />} />
          <Route path="/system" element={<PlaceholderPage title="系统模块" />} />
        </Routes>
      </main>
    </div>
  )
}

