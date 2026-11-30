| metric | A (1 task node) | B (scaled out) | C (scaled in) |
|---|---|---|---|
| MRTotalNodes | 2 to 2 (3 points) | 2 to 3 (5 points) | 3 to 3 (1 points) |
| MRActiveNodes | 2 to 2 (3 points) | 3 to 3 (5 points) | 2 to 2 (1 points) |
| CoreNodesRunning | 1 to 1 (3 points) | 1 to 1 (5 points) | 1 to 1 (1 points) |
| TaskNodesRunning | 1 to 1 (3 points) | 2 to 2 (5 points) | 1 to 1 (1 points) |
| ContainerAllocated | 7 to 7 (3 points) | 11 to 11 (5 points) | 0 to 0 (1 points) |
| ContainerPending | 58 to 58 (3 points) | 54 to 54 (5 points) | 0 to 0 (1 points) |
| AppsRunning | 1 to 1 (3 points) | 1 to 2 (5 points) | 0 to 0 (1 points) |

Checks (a scale event counts only if the metric itself changed):
- TaskNodesRunning: maximum A=1, B=2, C=1; scale-out visible: True; scale-in visible: True
- MRTotalNodes: maximum A=2, B=3, C=3; scale-out visible: True; scale-in visible: False
