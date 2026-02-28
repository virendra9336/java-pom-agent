#!/bin/bash

# Load .env file if it exists
if [ -f .env ]; then
  export $(cat .env | xargs)
fi

if [ -z "$OPENAI_API_KEY" ] || [ "$OPENAI_API_KEY" == "sk-proj-your-key-here" ]; then
  echo "Error: OPENAI_API_KEY is not set or is still the default value."
  echo "Please edit the .env file with your actual keys or export them."
  exit 1
fi

if [ -z "$GITHUB_TOKEN" ]; then
  echo "Warning: GITHUB_TOKEN is not set. PR creation will fail."
  echo "Please export GITHUB_TOKEN=ghp_... for full functionality."
fi

# Kill existing processes
pkill -f spring-boot
pkill -f vite

echo "Starting Backend..."
cd backend
mvn spring-boot:run > backend.log 2>&1 &
BACKEND_PID=$!
echo "Backend running on PID $BACKEND_PID (logs in backend/backend.log)"

cd ..

echo "Starting Frontend..."
cd frontend
npm run dev > frontend.log 2>&1 &
FRONTEND_PID=$!
echo "Frontend running on PID $FRONTEND_PID (logs in frontend/frontend.log)"

cd ..

echo "Application started!"
echo "Backend: http://localhost:8081"
echo "Frontend: http://localhost:5173"
echo "Press Ctrl+C to stop."

trap "kill $BACKEND_PID $FRONTEND_PID" INT
wait
