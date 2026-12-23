# Node 22+ is required for Node's built-in `node:sqlite` used by server/db.ts
FROM node:22-slim

WORKDIR /app

# Install dependencies first for better Docker layer caching
COPY package*.json ./
RUN npm install

# Copy application source and build Vite frontend + Express server bundle
COPY . .
RUN npm run build

ENV NODE_ENV=production
ENV PORT=3000

EXPOSE 3000

CMD ["npm", "start"]
