"""Qt requests values only for visible cells. Selections are keyed by stable IDs."""
from PySide6.QtCore import QAbstractTableModel, QModelIndex, Qt, Signal
from PySide6.QtWidgets import QAbstractItemView, QTableView

from .contracts import loads


class Rows(QAbstractTableModel):
    def __init__(self, headers, key, parent):
        super().__init__(parent)
        self.headers = headers
        self.key = key
        self.rows = []

    def rowCount(self, parent=QModelIndex()):
        return 0 if parent.isValid() else len(self.rows)

    def columnCount(self, parent=QModelIndex()):
        return 0 if parent.isValid() else len(self.headers)

    def headerData(self, section, orientation, role):
        if orientation == Qt.Orientation.Horizontal and role == Qt.ItemDataRole.DisplayRole:
            return self.headers[section]

    def replace(self, rows):
        self.beginResetModel()
        self.rows = rows
        self.endResetModel()


class WordRows(Rows):
    checkedChanged = Signal()

    def __init__(self, checked, parent):
        super().__init__(["勾选", "编号", "英文", "中文释义", "次数", "关联文章", "下次复习"], "id", parent)
        self.checked = checked
        self.states = {}

    def data(self, index, role):
        if not index.isValid():
            return
        row, col = self.rows[index.row()], index.column()
        if col == 0 and role == Qt.ItemDataRole.CheckStateRole:
            return Qt.CheckState.Checked if row["id"] in self.checked else Qt.CheckState.Unchecked
        if role in (Qt.ItemDataRole.DisplayRole, Qt.ItemDataRole.ToolTipRole):
            if col == 5:
                return "；".join(a["title"] for a in row["articles"])
            if col == 6:
                return self.states.get(row["id"], {}).get("due_date", "未学习")
            if col:
                return str(row[("id", "word", "chinese", "usageCount")[col - 1]])

    def flags(self, index):
        flags = super().flags(index)
        return flags | Qt.ItemFlag.ItemIsUserCheckable if index.column() == 0 else flags

    def setData(self, index, value, role):
        if not index.isValid() or index.column() != 0 or role != Qt.ItemDataRole.CheckStateRole:
            return False
        key = self.rows[index.row()]["id"]
        if value in (Qt.CheckState.Checked, Qt.CheckState.Checked.value):
            self.checked.add(key)
        else:
            self.checked.discard(key)
        self.dataChanged.emit(index, index, [role])
        self.checkedChanged.emit()
        return True

    def refresh_column(self, column):
        if self.rows:
            self.dataChanged.emit(self.index(0, column), self.index(len(self.rows) - 1, column))


class JobRows(Rows):
    def __init__(self, labels, parent):
        super().__init__(["文章", "状态", "进度", "生成设置", "创建时间"], "id", parent)
        self.labels = labels

    def data(self, index, role):
        if not index.isValid() or role not in (Qt.ItemDataRole.DisplayRole, Qt.ItemDataRole.ToolTipRole):
            return
        job = self.rows[index.row()]
        col = index.column()
        if col == 3:
            cfg = loads(job["config"])
            return f'Heart · {cfg["speed"]}× · CPU {cfg["cpuThreads"]}'
        return (job["title"], self.labels[job["state"]], f'{job["completed"]}/{job["total"]}',
                None, job["created_at"])[col]


class TaskRows(Rows):
    def __init__(self, labels, parent):
        super().__init__(["段落", "状态", "尝试次数", "错误信息"], "paragraph_index", parent)
        self.labels = labels

    def data(self, index, role):
        if index.isValid() and role in (Qt.ItemDataRole.DisplayRole, Qt.ItemDataRole.ToolTipRole):
            task = self.rows[index.row()]
            return (str(task["paragraph_index"] + 1), self.labels[task["state"]],
                    str(task["attempts"]), task["error"])[index.column()]


class DataTable(QTableView):
    def __init__(self, model, widths):
        super().__init__()
        self.setModel(model)
        self.setSelectionBehavior(QAbstractItemView.SelectionBehavior.SelectRows)
        self.setSelectionMode(QAbstractItemView.SelectionMode.SingleSelection)
        self.setEditTriggers(QAbstractItemView.EditTrigger.NoEditTriggers)
        self.verticalHeader().hide()
        self.horizontalHeader().setStretchLastSection(True)
        self.setAlternatingRowColors(True)
        for column, width in enumerate(widths):
            self.setColumnWidth(column, width)

    def replace_rows(self, rows):
        model = self.model()
        current = self.currentIndex()
        key = model.rows[current.row()][model.key] if current.isValid() else None
        x, y = self.horizontalScrollBar().value(), self.verticalScrollBar().value()
        model.replace(rows)
        if key is not None:
            for i, row in enumerate(rows):
                if row[model.key] == key:
                    self.setCurrentIndex(model.index(i, current.column()))
                    break
        self.horizontalScrollBar().setValue(x)
        self.verticalScrollBar().setValue(y)

    def update_progress(self, rows, last_column):
        model = self.model()
        key = model.key
        if len(rows) != len(model.rows) or any(a[key] != b[key] for a, b in zip(rows, model.rows)):
            self.replace_rows(rows)
            return
        for i, row in enumerate(rows):
            if row != model.rows[i]:
                model.rows[i] = row
                model.dataChanged.emit(model.index(i, 1), model.index(i, last_column))
