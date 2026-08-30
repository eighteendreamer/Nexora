rootProject.name = "Nexora_Server"

// 核心模块
include("Nexora_App")
include("Nexora_Core")

// 业务模块 - Core Modules
include("modules:Nexora_Tenant")
include("modules:Nexora_Organization")
include("modules:Nexora_IAM")
include("modules:Nexora_System")
include("modules:Nexora_Audit")

// 业务模块 - Business Modules
include("modules:Nexora_Project")
include("modules:Nexora_Requirement")
include("modules:Nexora_Task")
include("modules:Nexora_Issue")
include("modules:Nexora_TestCase")
include("modules:Nexora_Server")
include("modules:Nexora_Resource")
include("modules:Nexora_Monitor")
include("modules:Nexora_Log")
include("modules:Nexora_CICD")
include("modules:Nexora_Deployment")
include("modules:Nexora_Artifact")
include("modules:Nexora_Database")
include("modules:Nexora_Report")
include("modules:Nexora_Storage")
include("modules:Nexora_Notification")
include("modules:Nexora_Billing")
include("modules:Nexora_AI")

// 插件模块
include("plugins:Nexora_Plugin_API")
