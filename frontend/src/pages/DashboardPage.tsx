export function DashboardPage() {
  return (
    <section className="page-shell">
      <h1>Nexora 工作台</h1>
      <p>企业研发与运维一体化 SaaS 的基础框架已启动。</p>
      <div className="summary-grid">
        <article className="summary-card">
          <strong>后端</strong>
          <span>Spring Boot + Kotlin 骨架</span>
        </article>
        <article className="summary-card">
          <strong>前端</strong>
          <span>React + Vite + 路由骨架</span>
        </article>
        <article className="summary-card">
          <strong>规则</strong>
          <span>模块边界、租户隔离、动态配置</span>
        </article>
      </div>
    </section>
  )
}

