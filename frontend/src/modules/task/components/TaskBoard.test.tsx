import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";

import { canDropTaskOnColumn, type TaskBoardGroup } from "../lib/task-format";
import type { TaskSummary } from "../types";

import { TaskBoard } from "./TaskBoard";

const sampleTask: TaskSummary = {
  id: 101,
  code: "TASK000101",
  projectId: 1,
  title: "实现看板拖拽流转",
  taskType: "TASK",
  status: "TODO",
  priority: "P1",
  assigneeEmployeeId: 88,
  dueDate: null,
  estimatedHours: 4,
  actualHours: 0,
  labelIds: [],
  cycleId: null,
  updatedAt: "2026-12-06T00:00:00Z",
};

const groups: TaskBoardGroup[] = [
  { column: "TODO", label: "待办", tasks: [sampleTask] },
  { column: "IN_PROGRESS", label: "进行中", tasks: [] },
  { column: "REVIEW", label: "复核中", tasks: [] },
  { column: "DONE", label: "已完成", tasks: [] },
];

describe("TaskBoard 拖拽流转", () => {
  it("严格校验合法与非法跨步流转边", () => {
    expect(canDropTaskOnColumn("TODO", "IN_PROGRESS")).toBe(true);
    expect(canDropTaskOnColumn("TODO", "DONE")).toBe(false);
    expect(canDropTaskOnColumn("IN_PROGRESS", "REVIEW")).toBe(true);
    expect(canDropTaskOnColumn("REVIEW", "DONE")).toBe(true);
    expect(canDropTaskOnColumn("REVIEW", "IN_PROGRESS")).toBe(true);
    expect(canDropTaskOnColumn("DONE", "TODO")).toBe(false);
  });

  it("合法拖拽触发 onDropTask，跨步拖拽触发 onInvalidDrop，并显示真实成员姓名", () => {
    const onDropTask = vi.fn();
    const onInvalidDrop = vi.fn();
    const memberNames = new Map([[88, "张工"]]);

    render(
      <MemoryRouter>
        <TaskBoard
          groups={groups}
          draggable
          memberNames={memberNames}
          onDropTask={onDropTask}
          onInvalidDrop={onInvalidDrop}
        />
      </MemoryRouter>,
    );

    expect(screen.getByText("张工")).toBeInTheDocument();

    const card = screen.getByText("实现看板拖拽流转").closest("a")!;
    const inProgressColumn = screen.getByLabelText("进行中");
    const doneColumn = screen.getByLabelText("已完成");
    const dataTransfer = { setData: vi.fn(), effectAllowed: "move", dropEffect: "move" };

    fireEvent.dragStart(card, { dataTransfer });
    fireEvent.dragOver(inProgressColumn, { dataTransfer });
    fireEvent.drop(inProgressColumn, { dataTransfer });
    expect(onDropTask).toHaveBeenCalledWith(sampleTask, "IN_PROGRESS");

    fireEvent.dragStart(card, { dataTransfer });
    fireEvent.drop(doneColumn, { dataTransfer });
    expect(onInvalidDrop).toHaveBeenCalledWith(sampleTask, "DONE");
  });
});
