package com.mygym.app.data

/** Initial routine, taken from Training.html. */
object DefaultPlan {
    private fun ex(
        name: String,
        sets: Int,
        reps: String,
        rir: String,
        rest: String,
        weight: Double? = null,
        notes: String = "",
        mode: WeightMode = WeightMode.TOTAL,
    ) = Exercise(
        name = name, sets = sets, reps = reps, rir = rir, rest = rest,
        weightKg = weight, weightMode = mode, notes = notes,
    )

    fun create(): Plan = Plan(
        days = listOf(
            WorkoutDay(
                name = "Día 1 - Upper Strength",
                exercises = listOf(
                    ex("Barbell Bench Press (o DB)", 4, "5", "2", "2-3 min", 27.5,
                        "Calentamiento: 0kg×15 → 20kg×5", WeightMode.PER_SIDE),
                    ex("Dominadas lastradas/asistidas", 4, "5-6", "2", "2-3 min", null,
                        "Asistencia: -15 a -17.5 kg"),
                    ex("Overhead Press", 3, "6-8", "2", "2 min", 24.0),
                    ex("Remo con apoyo o barra", 3, "8-10", "2", "90-120 s", null,
                        "Empezar moderado y calibrar"),
                    ex("Face Pulls", 3, "15", "1-2", "60 s", null, "Ligero, salud del hombro"),
                    ex("Elevación de piernas colgado / Plancha lastrada", 3, "10-12 / 45-60 s", "1", "60 s"),
                ),
            ),
            WorkoutDay(
                name = "Día 2 - Lower Strength",
                exercises = listOf(
                    ex("Back Squat", 4, "5", "2", "2-3 min", 80.0),
                    ex("Peso muerto rumano", 3, "8-10", "2", "2 min", 60.0),
                    ex("Prensa de piernas", 3, "10-12", "2", "90 s", 100.0),
                    ex("Curl femoral (tumbado/sentado)", 3, "10-12", "1-2", "60-90 s", 40.0),
                    ex("Gemelo de pie", 4, "12-15", "1", "60 s"),
                    ex("Core lastrado (rueda/polea)", 3, "15", "1-2", "60 s"),
                ),
            ),
            WorkoutDay(
                name = "Día 3 - Upper Hypertrophy",
                exercises = listOf(
                    ex("Press inclinado con mancuernas", 4, "8-10", "2", "90 s", 26.0,
                        "Calentamiento: 12kg×10-12 → 20kg×5 → 23kg×3", WeightMode.PER_DUMBBELL),
                    ex("Remo sentado en polea", 4, "10-12", "2", "90 s", 60.0,
                        "Calentamiento: 40kg×10 → 50kg×5"),
                    ex("Elevaciones laterales", 4, "12-15", "1", "60 s", 8.0, "", WeightMode.PER_DUMBBELL),
                    ex("Jalón al pecho", 3, "10-12", "2", "90 s"),
                    ex("Curl de bíceps con mancuernas", 3, "10-12", "1-2", "60 s"),
                    ex("Tríceps polea / extensión sobre cabeza", 3, "10-12", "1-2", "60 s"),
                    ex("Plancha / core anti-rotación", 3, "45-60 s", "", "60 s"),
                ),
            ),
            WorkoutDay(
                name = "Día 4 - Lower Hypertrophy",
                exercises = listOf(
                    ex("Peso muerto (convencional o trap bar)", 4, "5", "2", "2-3 min", 85.0,
                        "Punto de partida: 85-90 kg"),
                    ex("Sentadilla búlgara", 3, "10-12/pierna", "2", "90 s", null, "Mancuerna en mano"),
                    ex("Extensión de cuádriceps", 3, "12-15", "1-2", "60-90 s"),
                    ex("Curl femoral sentado", 3, "12-15", "1-2", "60-90 s"),
                    ex("Gemelo sentado", 3, "15", "1", "60 s"),
                    ex("Finisher: cinta inclinada o bici suave", 1, "10-15 min", "", "", null,
                        "Zona 2, no esfuerzo máximo"),
                ),
            ),
            WorkoutDay(
                name = "Día 5 - Brazos y hombros (opcional)",
                exercises = listOf(
                    ex("Arnold Press o press hombro DB", 3, "10-12", "2", "90 s"),
                    ex("Elevaciones laterales", 3, "15-20", "1", "60 s"),
                    ex("Press cerrado o fondos", 3, "8-12", "1-2", "90 s"),
                    ex("Curl barra EZ o DB", 3, "10-12", "1-2", "60 s"),
                    ex("Curl martillo", 3, "12", "1", "60 s"),
                    ex("Tríceps en polea", 3, "12-15", "1", "60 s"),
                    ex("Circuito core (elev. piernas / plancha lateral / dead bug)", 3, "ronda", "", "45 s"),
                    ex("Paseo o bici suave", 1, "20-30 min", "", ""),
                ),
            ),
            WorkoutDay(
                name = "Día 6 - HIIT (ejemplo)",
                type = Category.HIIT,
                exercises = listOf(
                    ex("Burpees", 4, "30 s", "", "30 s"),
                    ex("Kettlebell swing", 4, "40 s", "", "30 s", 16.0, "", WeightMode.PER_DUMBBELL),
                    ex("Mountain climbers", 4, "30 s", "", "30 s"),
                    ex("Remo ergómetro (sprints)", 6, "250 m", "", "60 s"),
                ),
            ),
        ),
        currentIndex = 0,
    )
}
