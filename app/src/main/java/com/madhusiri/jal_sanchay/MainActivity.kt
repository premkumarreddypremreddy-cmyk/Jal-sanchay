package com.madhusiri.jal_sanchay

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import androidx.lifecycle.lifecycleScope
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.formatter.ValueFormatter
import com.madhusiri.jal_sanchay.databinding.ActivityMainBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.Calendar
import java.util.Locale

// Weather API Models
data class WeatherResponse(val list: List<ForecastItem>)
data class ForecastItem(val pop: Double) // pop = Probability of precipitation (0 to 1)

interface WeatherService {
    @GET("data/2.5/forecast")
    suspend fun getForecast(
        @Query("q") city: String,
        @Query("appid") apiKey: String
    ): WeatherResponse
}

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var database: AppDatabase

    companion object {
        private const val PREFS_NAME = "JalSanchayPrefs"
        private const val KEY_ROOF_AREA = "roof_area"
        private const val KEY_TANK_CAPACITY = "tank_capacity"
        private const val KEY_DARK_MODE = "dark_mode"

        private const val SQFT_TO_SQM = 0.0929
        private const val RUNOFF_COEFFICIENT = 0.8
        private const val AVG_HOUSEHOLD_USAGE_PER_DAY = 500.0 // liters

        // Note: Replace with a real API key from OpenWeatherMap
        private const val WEATHER_API_KEY = "85880f0e017d23d8b375b63750800e0b"
        private const val DEFAULT_CITY = "New Delhi"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply theme before super.onCreate
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val isDarkMode = prefs.getBoolean(KEY_DARK_MODE, false)
        AppCompatDelegate.setDefaultNightMode(
            if (isDarkMode) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )

        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        database = AppDatabase.getDatabase(this)

        binding.switchDarkMode.isChecked = isDarkMode
        loadSetupData()
        observeData()
        fetchWeather()

        binding.btnSaveSetup.setOnClickListener { saveSetupData() }
        binding.btnAddData.setOnClickListener { addRainfallData() }
        binding.btnTips.setOnClickListener { showTipsDialog() }
        binding.btnShare.setOnClickListener { shareSavings() }

        binding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            toggleDarkMode(isChecked)
        }
    }

    private fun fetchWeather() {
        lifecycleScope.launch {
            try {
                val retrofit = Retrofit.Builder()
                    .baseUrl("https://api.openweathermap.org/")
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
                val service = retrofit.create(WeatherService::class.java)
                val response = service.getForecast(DEFAULT_CITY, WEATHER_API_KEY)
                val nextPop = response.list.firstOrNull()?.pop ?: 0.0
                binding.tvRainProbability.text = getString(R.string.rain_probability_format, (nextPop * 100).toInt())
            } catch (e: Exception) {
                binding.tvRainProbability.text = getString(R.string.weather_unavailable)
            }
        }
    }

    private fun toggleDarkMode(isEnabled: Boolean) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit {
            putBoolean(KEY_DARK_MODE, isEnabled)
        }
        AppCompatDelegate.setDefaultNightMode(
            if (isEnabled) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
    }

    private fun shareSavings() {
        val total = binding.tvTotalSavings.text.toString()
        val impact = binding.tvImpactScore.text.toString()
        val shareText = getString(R.string.share_savings_text, total, impact)

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        startActivity(Intent.createChooser(intent, "Share My Savings"))
    }

    private fun loadSetupData() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val roofArea = prefs.getFloat(KEY_ROOF_AREA, 0f)
        val tankCapacity = prefs.getFloat(KEY_TANK_CAPACITY, 0f)

        if (roofArea > 0) binding.etRoofArea.setText(String.format(Locale.US, "%.1f", roofArea))
        if (tankCapacity > 0) binding.etTankCapacity.setText(String.format(Locale.US, "%.1f", tankCapacity))
    }

    private fun saveSetupData() {
        val areaStr = binding.etRoofArea.text.toString()
        val capacityStr = binding.etTankCapacity.text.toString()

        if (areaStr.isBlank() || capacityStr.isBlank()) {
            Toast.makeText(this, "Please enter both roof area and tank capacity", Toast.LENGTH_SHORT).show()
            return
        }

        val area = areaStr.toFloatOrNull()
        val capacity = capacityStr.toFloatOrNull()

        if (area == null || capacity == null) {
            Toast.makeText(this, "Invalid input. Please enter numeric values.", Toast.LENGTH_SHORT).show()
            return
        }

        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit {
            putFloat(KEY_ROOF_AREA, area)
            putFloat(KEY_TANK_CAPACITY, capacity)
        }

        Toast.makeText(this, "Setup saved successfully", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            database.rainfallDao().getTotalLitersSaved().collectLatest { total ->
                updateDashboard(total ?: 0.0)
            }
        }
    }

    private fun addRainfallData() {
        val rainfallStr = binding.etRainfall.text.toString()
        if (rainfallStr.isBlank()) {
            Toast.makeText(this, "Please enter rainfall amount", Toast.LENGTH_SHORT).show()
            return
        }

        val rainfallMm = rainfallStr.toDoubleOrNull()
        if (rainfallMm == null) {
            Toast.makeText(this, "Invalid rainfall value", Toast.LENGTH_SHORT).show()
            return
        }

        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val roofArea = prefs.getFloat(KEY_ROOF_AREA, 0f).toDouble()

        if (roofArea <= 0) {
            Toast.makeText(this, "Please save roof area in Setup first", Toast.LENGTH_SHORT).show()
            return
        }

        val litersSaved = roofArea * rainfallMm * SQFT_TO_SQM * RUNOFF_COEFFICIENT

        lifecycleScope.launch {
            val record = RainfallRecord(
                date = System.currentTimeMillis(),
                rainfallMm = rainfallMm,
                litersSaved = litersSaved
            )
            database.rainfallDao().insert(record)
            binding.etRainfall.text?.clear()
            Toast.makeText(this@MainActivity, getString(R.string.saved_liters_format, litersSaved), Toast.LENGTH_SHORT).show()
        }
    }

    private fun observeData() {
        lifecycleScope.launch {
            database.rainfallDao().getTotalLitersSaved().collectLatest { total ->
                updateDashboard(total ?: 0.0)
            }
        }

        lifecycleScope.launch {
            val calendar = Calendar.getInstance()
            calendar.set(Calendar.DAY_OF_MONTH, 1)
            calendar.set(Calendar.HOUR_OF_DAY, 0)

            database.rainfallDao().getMonthlyLitersSaved(calendar.timeInMillis).collectLatest { monthlyTotal ->
                binding.tvLitersToday.text = getString(R.string.liters_saved_month_format, monthlyTotal ?: 0.0)
            }
        }

        lifecycleScope.launch {
            database.rainfallDao().getAllRecords().collectLatest { records ->
                updateChart(records)
            }
        }
    }

    private fun updateDashboard(totalSaved: Double) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val tankCapacity = prefs.getFloat(KEY_TANK_CAPACITY, 0f).toDouble()

        binding.tvTotalSavings.text = getString(R.string.lifetime_total_format, totalSaved)

        var percentage = 0
        if (tankCapacity > 0) {
            percentage = if (totalSaved >= tankCapacity) 100 else ((totalSaved / tankCapacity) * 100).toInt()
            binding.waterTankProgress.progress = percentage
            binding.tvTankPercentage.text = getString(R.string.tank_percentage_format, percentage)
        }

        val waterDays = (totalSaved / AVG_HOUSEHOLD_USAGE_PER_DAY).toInt()
        binding.tvImpactScore.text = getString(R.string.impact_score_format, waterDays)

        updateAiInsight(percentage)
    }

    private fun updateAiInsight(percentage: Int) {
        val tip = when {
            percentage >= 80 -> getString(R.string.ai_tip_high, percentage)
            percentage >= 50 -> getString(R.string.ai_tip_medium, percentage)
            percentage > 0 -> getString(R.string.ai_tip_low, percentage)
            else -> getString(R.string.ai_tip_empty)
        }
        binding.tvAiTip.text = tip
    }

    private fun updateChart(records: List<RainfallRecord>) {
        val calendar = Calendar.getInstance()
        val monthlyData = records.groupBy {
            calendar.timeInMillis = it.date
            calendar.get(Calendar.MONTH)
        }.mapValues { entry -> entry.value.sumOf { it.litersSaved } }

        val monthNames = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val entries = monthlyData.map { (month, total) ->
            BarEntry(month.toFloat(), total.toFloat())
        }.sortedBy { it.x }

        if (entries.isEmpty()) return

        val dataSet = BarDataSet(entries, "Liters Saved per Month")
        dataSet.color = "#1976D2".toColorInt()
        dataSet.valueTextColor = Color.BLACK
        dataSet.valueTextSize = 10f

        val barData = BarData(dataSet)
        binding.barChart.apply {
            data = barData
            description.isEnabled = false
            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                setDrawGridLines(false)
                valueFormatter = object : ValueFormatter() {
                    override fun getFormattedValue(value: Float): String {
                        return monthNames.getOrNull(value.toInt()) ?: ""
                    }
                }
            }
            axisLeft.setDrawGridLines(true)
            axisRight.isEnabled = false
            animateY(1000)
            invalidate()
        }
    }

    private fun showTipsDialog() {
        val tips = arrayOf(
            "1. Keep your roof clean to prevent debris from entering the tank.",
            "2. Install a 'First Flush' diverter to discard the first few minutes of rain.",
            "3. Use a filter mesh to keep out leaves and insects.",
            "4. Periodically inspect pipes for leaks or blockages.",
            "5. Use harvested water for gardening, flushing, and cleaning.",
            "6. Direct overflow to ground recharge pits."
        )

        AlertDialog.Builder(this)
            .setTitle("Water Harvesting Tips")
            .setItems(tips, null)
            .setPositiveButton("Got it", null)
            .show()
    }
}
