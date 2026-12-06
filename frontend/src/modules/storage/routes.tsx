import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { StorageObjectsPage } from "./pages/StorageObjectsPage";
import { STORAGE_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的 Nexora_Storage 路由。 */
export const storageRoutes = (
  <Route
    path="/storage"
    element={
      <RequirePermission permission={STORAGE_PERMISSIONS.VIEW}>
        <StorageObjectsPage />
      </RequirePermission>
    }
  />
);
