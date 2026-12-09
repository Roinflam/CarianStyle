package pers.roinflam.carianstyle.utils.helper.task;


import javax.annotation.Nonnull;
import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import pers.roinflam.carianstyle.event.ServerTickEvent;

// 所有任务挂在一个全局监听上，不各自注册总线；initialDelay <= 1 的一次性任务走 nextTickQueue，省掉 ConcurrentHashMap 的 put / remove。
// 任务数超过上限只打一次警告，不丢任务。
// 服务器 tick 的监听放在 SynchronizationTaskTicker，不能放本类：总线不许被登记类的父类带监听方法，任务子类以后一被登记就会抛异常。
public abstract class SynchronizationTask implements Runnable {

    private static final int WARN_THRESHOLD = 1500;

    private static volatile boolean warnPrinted = false;

    private static final TaskManager MANAGER = new TaskManager();

    private static final AtomicInteger ID_GENERATOR = new AtomicInteger(0);

    protected final int taskId;

    protected final boolean cycle;

    protected final int initialDelay;

    protected final int delay;

    protected volatile boolean started = false;

    protected boolean first = true;

    protected int tick = 0;

    public SynchronizationTask() {
        this(0);
    }

    public SynchronizationTask(int initialDelay) {
        this(initialDelay, -1);
    }

    public SynchronizationTask(int initialDelay, int delay) {
        this.taskId = ID_GENERATOR.incrementAndGet();
        this.cycle = delay >= 0;
        this.initialDelay = initialDelay;
        this.delay = delay;
    }

    public static boolean cancel(int taskId) {
        return MANAGER.cancelTask(taskId);
    }

    public int getTaskId() {
        return taskId;
    }

    public synchronized void start() {
        if (!started) {
            started = true;
            MANAGER.addTask(this);
        }
    }

    // 可以在 run() 里调来停周期任务；nextTickQueue 里的移不掉，靠执行前再看一眼 started
    public synchronized void cancel() {
        if (started) {
            started = false;
            MANAGER.removeTask(taskId);
        }
    }

    boolean onTick() {
        if (!started) {
            return true;
        }

        tick++;

        if (first) {
            if (tick >= initialDelay) {
                first = false;
                tick = 0;

                try {
                    this.run();
                } catch (Exception e) {
                    e.printStackTrace();
                }

                if (!cycle) {
                    started = false;
                    return true;
                }
            }
        } else {
            if (cycle && tick >= delay) {
                tick = 0;

                try {
                    this.run();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }

        return !started;
    }

    public static int getActiveTaskCount() {
        return MANAGER.getActiveCount();
    }

    public static String getStats() {
        return MANAGER.getStats();
    }

    static void onServerTick(@Nonnull ServerTickEvent.Pre evt) {
        MANAGER.onServerTick(evt);
    }

    private static class TaskManager {

        private final Map<Integer, SynchronizationTask> tasks = new ConcurrentHashMap<>();

        private final Queue<SynchronizationTask> nextTickQueue = new ConcurrentLinkedQueue<>();

        // 监听启动时就登记了，没加过任务之前每刻一进来就返回
        private volatile boolean registered = false;

        private volatile long totalNextTickProcessed = 0;

        void addTask(@Nonnull SynchronizationTask task) {
            ensureRegistered();

            if (!task.cycle && task.initialDelay <= 1) {
                nextTickQueue.offer(task);
                return;
            }

            // 超限只打警告，不丢任务
            int currentSize = tasks.size();
            if (currentSize >= WARN_THRESHOLD && !warnPrinted) {
                warnPrinted = true;
                System.err.println("[卡利亚式附魔] 警告：同步任务数量已达 " + currentSize
                        + "，可能存在任务泄漏，请检查。");
            }

            tasks.put(task.getTaskId(), task);
        }

        void removeTask(int taskId) {
            tasks.remove(taskId);
        }

        boolean cancelTask(int taskId) {
            SynchronizationTask task = tasks.remove(taskId);
            if (task != null) {
                task.started = false;
                return true;
            }
            return false;
        }

        private void ensureRegistered() {
            if (!registered) {
                registered = true;
            }
        }

        void onServerTick(@Nonnull ServerTickEvent.Pre evt) {
            if (!registered) {
                return;
            }

            int nextTickCount = 0;
            SynchronizationTask fastTask;
            while ((fastTask = nextTickQueue.poll()) != null) {
                if (!fastTask.started) {
                    continue;
                }

                try {
                    fastTask.run();
                } catch (Exception e) {
                    e.printStackTrace();
                }
                fastTask.started = false;
                nextTickCount++;
            }
            if (nextTickCount > 0) {
                totalNextTickProcessed += nextTickCount;
            }

            if (tasks.isEmpty()) {
                if (warnPrinted) {
                    warnPrinted = false;
                }
                return;
            }

            Iterator<Map.Entry<Integer, SynchronizationTask>> iterator = tasks.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<Integer, SynchronizationTask> entry = iterator.next();
                SynchronizationTask task = entry.getValue();

                if (task.onTick()) {
                    iterator.remove();
                }
            }
        }

        int getActiveCount() {
            return tasks.size() + nextTickQueue.size();
        }

        String getStats() {
            return String.format("[SynchronizationTask] 长期任务: %d | nextTick队列: %d | 累计处理nextTick: %d",
                    tasks.size(), nextTickQueue.size(), totalNextTickProcessed);
        }
    }
}
